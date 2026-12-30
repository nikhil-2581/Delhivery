# Manual end-to-end testing

Last full manual run: 2026-12-30 (stages 1-7 passed before the latest changes).
Pending manual run before the next push: rows marked NEW below.

Use Bruno or Postman for every request except the OAuth2 login start, which needs a browser (redirects to Google/GitHub and back).

## 1. Start the system

1. Start Docker Desktop.
2. From the repo root: `docker compose up -d`, then `docker compose ps` (Postgres on host port 5431, Mongo on 27017).
3. Each IntelliJ run configuration must load `.env` (Run > Edit Configurations > Environment variables, or the EnvFile plugin). UserService and OrderService must share the same `JWT_SECRET`.
4. Start UserService (8081), then OrderService (8082), then NotificationService (8083).
   Only the databases are hard startup dependencies; services call each other per request. NotificationService can be down without breaking orders.

Fresh database volume: works since 2026-12-30 (`role` is a plain varchar now). After pulling the config cleanup, `docker compose up -d` recreates the Postgres container once (the data volume is kept).

## 2. Client setup

Create an environment named `local` and select it in the top-right dropdown.

| Variable | Value |
|---|---|
| `user` | `http://localhost:8081` |
| `order` | `http://localhost:8082` |
| `notif` | `http://localhost:8083` |
| `aliceToken`, `bobToken`, `adminToken`, `danToken`, `oauthToken` | filled by scripts |
| `newToken` | token from 1.4 (register) |
| `aliceId`, `orderId`, `cancelOrderId` | filled by scripts |

Saving response values:

| Capture | Bruno (Vars tab > Post Response) | Postman (Scripts > Post-response) |
|---|---|---|
| token from login | name `aliceToken`, value `res.body.token` | `pm.environment.set("aliceToken", pm.response.json().token);` |
| id from `/users/me` | name `aliceId`, value `res.body.id` | `pm.environment.set("aliceId", pm.response.json().id);` |
| id from `POST /orders` | name `orderId`, value `res.body.id` | `pm.environment.set("orderId", pm.response.json().id);` |

`bru.setEnvVar(...)` works only in Bruno's Script tab (Post Response). `ReferenceError: bru is not defined` means you are in Postman or in the wrong tab.

Passing a token: Auth tab > Bearer Token > `{{aliceToken}}`. To avoid repeating it, set Bearer auth at collection level and use "inherit" on requests; override per request for other users, and use No Auth on login requests.

Seeded users (alice and bob are CUSTOMER, admin is ADMIN, Dan is DRIVER): emails and test passwords are in `UserService/src/main/java/com/cryptic/config/DataSeeder.java`.

Status codes: 401 means no/invalid/expired token (log in again); 403 means valid token but the role or owner is not allowed.

## 3. Test stages (run in order)

### Stage 1: login (UserService, database, JWT issuing)

| # | Request | As | Expect |
|---|---|---|---|
| 1.1 | `POST {{user}}/auth/login` `{"email","password"}` | alice | 200, `token`, `role: CUSTOMER`; save `aliceToken` |
| 1.2 | same | bob, admin, Dan | 200; save `bobToken`, `adminToken`, `danToken` |
| 1.3 | same, wrong password | alice | 401 |
| 1.4 | `POST {{user}}/auth/register` `{name,email,phone,password}` (use a new email each run) | none | 200, role always CUSTOMER; save `newToken` |

### Stage 2: profile and ownership (JWT validation, self-or-admin)

| # | Request | As | Expect |
|---|---|---|---|
| 2.1 | `GET {{user}}/users/me` | alice | 200, no `passwordHash`; save `aliceId` |
| 2.2 | `GET {{user}}/users/me/addresses/default` | alice | 200, 12 MG Road |
| 2.3 | `GET {{user}}/users/{{aliceId}}` | bob | 403 |
| 2.4 | same | admin | 200 |
| 2.5 | `GET {{user}}/users/{{aliceId}}/contact` | Dan / bob | 200 / 403 |
| 2.6 | `GET {{user}}/users/me` | No Auth | 401 |
| 2.7 NEW | `GET {{user}}/users/me/addresses` | new user (`newToken`), before 2.8 | 200, `[]` |
| 2.8 NEW | `POST {{user}}/users/me/addresses` `{"label":"Office","line1":"7 Residency Rd","city":"Bengaluru","pincode":"560025"}` | new user | 201, `isDefault: true` (first address is always the default) |
| 2.9 NEW | same body with another label and `"isDefault":true` | new user | 201; `GET /users/me/addresses/default` now returns this one, and the Office address shows `isDefault: false` |
| 2.10 NEW | `POST {{user}}/users/me/addresses` without `line1` | alice | 400 `label, line1, city and pincode are required` |
| 2.11 NEW | `POST {{user}}/users/me/addresses` | No Auth | 401 |

### Stage 3: place an order (OrderService -> UserService, pricing, notification)

Body:
```json
{"items":[{"name":"Biryani","quantity":2,"unitPrice":250}],"couponCode":"SAVE50"}
```

| # | Request | As | Expect |
|---|---|---|---|
| 3.1 | `POST {{order}}/orders` | alice | 200, status PLACED, subtotal 500, discount 50, delivery address set; save `orderId` |
| 3.2 | same | Dan or admin | 403 (only CUSTOMER orders) |
| 3.3 NEW | same | new user before 2.8 / after 2.8 | 400 (no default address) / 200 |
| 3.4 NEW | same | No Auth | 401 (was 403 before 2026-12-30) |

Coupons: `FIRST10`, `SAVE50`, `FLAT100` (see `PricingService`).

### Stage 4: read orders (order ownership)

| # | Request | As | Expect |
|---|---|---|---|
| 4.1 | `GET {{order}}/orders/{{orderId}}` | alice / bob / Dan | 200 / 403 / 200 |
| 4.2 | `GET {{order}}/orders/user/{{aliceId}}` | alice / bob | 200 list / 403 |

### Stage 5: status lifecycle (state machine, DRIVER role)

`PATCH {{order}}/orders/{{orderId}}/status` with body `{"status":"..."}`

| # | Status | As | Expect |
|---|---|---|---|
| 5.1 | CONFIRMED | alice | 403 |
| 5.2 | CONFIRMED | Dan | 200 |
| 5.3 | PREPARING, OUT_FOR_DELIVERY, DELIVERED in turn | Dan | 200 each |
| 5.4 | CANCELLED (after DELIVERED) | Dan | 400 invalid transition |

### Stage 5b: customer self-cancel (NEW)

Place a fresh order as alice (3.1) and save its id as `cancelOrderId`. `POST {{order}}/orders/{{cancelOrderId}}/cancel`, no body.

| # | Step | As | Expect |
|---|---|---|---|
| 5.5 | cancel | bob | 403 (not the owner) |
| 5.6 | cancel | Dan | 403 (customers only; drivers use PATCH) |
| 5.7 | cancel | No Auth | 401 |
| 5.8 | cancel | alice | 200, status CANCELLED; a "update" EMAIL appears in 6.1 |
| 5.9 | cancel again | alice | 400 `Cannot transition from CANCELLED to CANCELLED` |
| 5.10 | cancel `{{orderId}}` (the DELIVERED one from stage 5) | alice | 400 invalid transition |
| 5.11 | cancel a non-existent id, e.g. `/orders/999999/cancel` | alice | 404 |

### Stage 6: notifications (MongoDB, failure isolation)

| # | Step | Expect |
|---|---|---|
| 6.1 | `GET {{notif}}/notifications/logs/alice@example.com` (no auth) | EMAIL entry for the order |
| 6.2 | Stop NotificationService, repeat 3.1 | Order still 200, within about 2 s; `logs/order-service.log` shows `WARN ... Notification to ... failed`. Restart the service afterwards |
| 6.3 NEW | `POST {{notif}}/notifications/send` `{"channel":"EMAIL","subject":"s","body":"b"}` (no recipient) | 400 `recipient and channel are required` (was 500) |
| 6.4 NEW | `GET {{notif}}/notifications/logs/nobody@example.com` | 200, `[]` |

### Stage 7: OAuth2 (browser, then client)

1. Browser: `http://localhost:8081/oauth2/authorization/github` (or `/google`).
2. Existing user: 200 JSON with `token`. Save it as `oauthToken`, then `GET {{user}}/users/me` with Bearer `{{oauthToken}}` -> 200.
3. New user: 202 `PROFILE_INCOMPLETE` with a `profileToken`. Complete it (the profileToken goes in the body, not the Auth header):
   ```
   POST {{user}}/auth/oauth2/complete-profile
   Auth: No Auth
   {"profileToken":"<from the 202>","name":"...","phone":"..."}
   ```
   Expect 200 with an access token.
4. Negative check: send an access token as `profileToken` -> 401 "This is an access token, not a profileToken".

Notes:
- `"profileToken is required"` means the token was sent as a header instead of in the body.
- Logging in with a GitHub account whose email already exists (for example created via Google) logs into that existing account, so the response shows `"provider":"google"`. That is account linking by email; it is only safe when the provider reports the email as verified.
- To see a real 202, use an account whose email is not yet in `userdb`.
- Do not paste live tokens into shared places; they are valid for 24 hours.

## 4. Endpoint reference

| Service | Method and path | Who |
|---|---|---|
| User | `POST /auth/register`, `POST /auth/login` | public |
| User | `GET /oauth2/authorization/{google\|github}` (browser) | public |
| User | `POST /auth/oauth2/complete-profile` (profileToken in body) | public |
| User | `GET /users/me`, `GET /users/me/addresses`, `GET /users/me/addresses/default`, `POST /users/me/addresses` | any logged-in user, own data |
| User | `GET /users/{id}`, `/users/{id}/addresses`, `/users/{id}/addresses/default` | self or ADMIN |
| User | `GET /users/{id}/contact` | DRIVER, ADMIN |
| Order | `POST /orders` | CUSTOMER |
| Order | `GET /orders/{id}` | owner, DRIVER, ADMIN |
| Order | `GET /orders/user/{userId}` | self or ADMIN |
| Order | `PATCH /orders/{id}/status` | DRIVER, ADMIN |
| Order | `POST /orders/{id}/cancel` | owning CUSTOMER, only from PLACED or CONFIRMED |
| Notification | `POST /notifications/send`, `GET /notifications/logs/{recipient}` | internal, unsecured |

## 5. Pass criteria

All stages return the expected codes. If something fails, the first mismatching request is usually the root cause of later failures; capture its status code and response body.
