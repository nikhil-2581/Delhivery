# Interview revision notes

Each topic follows the same shape: what was built, why, the trade-off, then follow-up questions an interviewer is likely to ask, with short answers. Keep answers to two or three sentences when speaking; go deeper only when asked.

Last updated: 2026-12-30 (end of Edition 5).

## 1. The 60-second pitch

Delihvery is a food delivery backend split into three Spring Boot services: UserService (accounts, JWT, OAuth2, addresses, PostgreSQL), OrderService (orders, pricing, coupons, status lifecycle, PostgreSQL), and NotificationService (email/SMS stub, MongoDB). Each service owns its own database and they talk over REST. Security is stateless JWT with three roles, plus Google and GitHub login. It is built edition by edition; next come containers, Kafka events, observability and Kubernetes.

Follow-ups:
- Why microservices for a project this size? Honest answer: as a learning vehicle for distributed-system problems (data ownership, auth across services, partial failure). For a real product at this size I would start with a modular monolith and split when team or scaling boundaries appear.
- What was the hardest part? Authorization across services: making sure the user identity always comes from a verified token, never from request data, without OrderService calling back to UserService on every request.

## 2. Database per service

What: `userdb`, `orderdb` (PostgreSQL) and a Mongo database for notifications. No service reads another's database; OrderService keeps its own mirror DTOs (`UserProfile`, `Address`) instead of a shared model library.

Why: each service can change its schema and deploy independently, and a bad query in one service cannot lock another's tables.

Trade-off: no cross-service joins or transactions. The order stores a copy of the delivery address (a snapshot), which is actually correct for orders: the address at the time of ordering must not change when the user edits their profile later.

Follow-ups:
- How do you keep data consistent across services? Today: synchronous REST plus snapshots. Next (Edition 7): events with a transactional outbox, so the order write and the event publish cannot diverge.
- Why no shared DTO library? It couples deploys: changing the shared jar forces every service to rebuild. Mirror DTOs let OrderService read only the fields it needs (tolerant reader).
- Why MongoDB for notifications? Logs are append-only, schema-flexible documents with no relations; a document store fits and shows polyglot persistence.

## 3. Stateless JWT

What: UserService issues an HS384-signed access token with `sub`, `uid` (user id), `role` and a 24 h expiry. OrderService validates it locally with the same `jwt.secret`; there is no call back to UserService.

Why: no session store and no per-request auth call, so services scale horizontally and stay up when UserService is slow.

Trade-off: tokens cannot be revoked before they expire, and every service holds a secret that can also mint tokens.

Follow-ups:
- How would you revoke a token? Short-lived access tokens (5 to 15 minutes) plus refresh tokens, or a denylist of token ids in Redis checked on each request (which brings some state back).
- HS256/HS384 vs RS256? With HMAC every verifier can also sign. With RS256, UserService keeps the private key and publishes a JWKS endpoint; other services only verify. I would move to RS256 when more services join (Edition 9 gateway).
- Why a `uid` claim when `sub` is the email? Emails can change and are not the primary key; an immutable signed id lets OrderService enforce ownership (`order.userId == principal.id()`) without looking anything up.
- What happens to old tokens without `uid`? They are rejected (401) by both services, so users simply log in again.

## 4. Token relay between services

What: when OrderService calls UserService (for `/users/me` and the default address), it forwards the caller's own `Authorization` header.

Why: UserService applies its normal rules to the real caller; no service-level super-token exists that could read any user's data.

Trade-off: it only works inside a user request. Background jobs (Kafka consumers, schedulers) need a different identity, such as a client-credentials token with a narrow scope.

Follow-ups:
- Why not let OrderService call `/users/{id}` with an admin token? That would give OrderService more power than it needs (least privilege) and turn any OrderService bug into a data leak.
- Why does the status-change notification use `/users/{id}/contact`? The caller there is a DRIVER, who cannot read the customer's `/me`. The contact endpoint returns only id, name and email and is DRIVER/ADMIN only, a deliberately narrow view.

## 5. Two security filter chains in UserService

What: chain 1 (`/oauth2/**`, `/login/**`) uses a session, because the OAuth2 redirect dance needs to keep the `state` parameter between redirects. Chain 2 (everything else) is stateless JWT and returns 401 JSON instead of redirecting to a login page.

Why: an API client should get a 401, not an HTML redirect, while the browser-based OAuth2 flow genuinely needs short-lived server state.

Follow-ups:
- What is the `state` parameter for? CSRF protection for the OAuth2 callback: it ties the callback to the browser that started the login.
- Why is CSRF disabled on the API chain? CSRF exploits cookies the browser sends automatically. The API uses a bearer header that a malicious site cannot attach, so CSRF tokens add nothing there.

## 6. OAuth2 login and profile completion

What: Google/GitHub login. An existing user gets a JWT directly. A new user gets 202 `PROFILE_INCOMPLETE` and a short-lived signed `profileToken` (with a purpose claim); they post it with name and phone to `/auth/oauth2/complete-profile` to receive a real access token.

Why: providers do not reliably supply a phone number, which orders need. The profileToken proves who is completing the profile, so the client cannot just claim an email.

Trade-off: an extra round trip for new users.

Follow-ups:
- Why not trust an email sent in the complete-profile body? Anyone could complete (and take over) someone else's pending account. Identity must come from something signed.
- Why can't the profileToken be used as an access token? It carries a different purpose claim and is checked for it; the access-token filter rejects it, and the complete-profile endpoint rejects access tokens with an explicit message.
- Account linking: a GitHub login with an email already registered via Google logs into the same account. Risk: account takeover if a provider returns an unverified email. Mitigation, already in place: Google logins are refused unless `email_verified` is true, and for GitHub the `/user/emails` lookup takes the primary verified address, else any verified one, else refuses. A stronger option is asking the user to confirm the link.
- Where is the GitHub email from when the profile hides it? The `/user/emails` API, using the `user:email` scope.

## 7. Authorization and IDOR prevention

What: roles CUSTOMER, DRIVER, ADMIN (authority `ROLE_` + role). URL rules in `SecurityConfig` for coarse checks, `@PreAuthorize` / `@PostAuthorize` for ownership:
- `/users/{id}` and its addresses: self or ADMIN. `/users/{id}/contact`: DRIVER or ADMIN.
- `GET /orders/{id}`: owner, DRIVER or ADMIN (`@PostAuthorize`, checked after loading the order).
- `POST /orders` and `POST /orders/{id}/cancel`: CUSTOMER; cancel also checks ownership in the service.
- `/me` endpoints take the id from the token, so there is nothing to tamper with.

Why: the original API trusted `userId` in the order body and returned any profile to any logged-in user, a classic IDOR (insecure direct object reference).

Follow-ups:
- 401 vs 403? 401: we do not know who you are (no, invalid or expired token). 403: we know who you are and you are not allowed. OrderService used to return 403 for a missing token; both services now return 401.
- Why `@PostAuthorize` for `GET /orders/{id}`? The owner is only known after loading the order. The cost is that the query runs even for a forbidden caller, which is fine for a read.
- Why do drivers see all orders? Orders are not assigned to drivers yet. Once they are, the rule becomes "assigned driver only".
- Registration always creates CUSTOMER. Why? The client used to be able to send `role: ADMIN` (mass assignment / privilege escalation).

## 8. Order status state machine

What: `PLACED -> CONFIRMED -> PREPARING -> OUT_FOR_DELIVERY -> DELIVERED`; `CANCELLED` only from PLACED or CONFIRMED. A transition map in `OrderStatusService` is the single source of truth; illegal moves return 400.

Why: invalid states (cancelling a delivered order) are rejected in one place, whoever calls it: driver PATCH, admin, or customer self-cancel.

Follow-ups:
- Who can cancel? The owning customer via `POST /orders/{id}/cancel`, drivers and admins via PATCH. Both paths go through the same validation.
- Two drivers update the same order at once? Today the last write wins. Fix: optimistic locking with a `@Version` column, so the second update gets a conflict (409) and retries.
- Why a map instead of the State pattern? Six states with no per-state behaviour; a table is easier to read and test. The State pattern pays off when states carry behaviour.

## 9. Pricing

What: `BigDecimal` money, free delivery from 299, coupons `FIRST10`, `SAVE50`, `FLAT100`. The order stores subtotal, delivery fee, discount and total.

Follow-ups:
- Why not `double`? Binary floating point cannot represent 0.1 exactly; money needs exact decimal arithmetic and explicit rounding.
- Why store the computed totals rather than recompute? Prices and coupon rules change; the order must keep what the customer actually paid.
- Coupon abuse (FIRST10 every time)? Needs per-user usage tracking and limits, ideally a coupon table rather than constants.

## 10. Notifications and partial failure

What: NotificationService is internal and unsecured. `NotificationClient` catches every failure and logs a WARN, so a notification problem never fails or rolls back an order. The RestTemplate has 2 s connect and 3 s read timeouts.

Why: the notification is a side effect. Losing one is better than refusing an order.

Trade-off: notifications can be lost silently (now at least logged). The order is committed even if no email was sent.

Follow-ups:
- Why timeouts? Without them a hung NotificationService would block the request thread and hold the DB transaction open, so one slow dependency would take OrderService down too (cascading failure).
- How would you stop losing notifications? Transactional outbox: write the event to an outbox table in the same transaction as the order, and publish it to Kafka asynchronously with retries (Edition 7). Consumers must be idempotent because delivery is at-least-once.
- Retry inside the request? Not synchronously: it multiplies latency. Retries belong in the async consumer, with backoff and a dead-letter topic.
- Why is NotificationService unsecured? It is internal only, by design for now. In Kubernetes it would sit behind a network policy, or use mTLS or service tokens.
- Circuit breaker? Resilience4j in Edition 9: after repeated failures, skip the call immediately instead of waiting for timeouts.

## 11. Addresses and the single-default invariant

What: `POST /users/me/addresses` and `GET /users/me/addresses`. The first address becomes the default; adding a new default demotes the old one in the same transaction.

Why: OrderService needs a default address to place an order, so a user with addresses always has exactly one default and clients never need a separate "set default" call.

Trade-off: the invariant lives in application code. Two simultaneous "make default" requests could both end up default.

Follow-ups:
- How would you enforce it in the database? A partial unique index: `CREATE UNIQUE INDEX ON addresses(user_id) WHERE is_default`. Hibernate `ddl-auto` cannot create it, so it is the first migration for when Flyway returns.
- Why does a new user get `[]` and not 404 for their addresses? An empty collection is a valid answer; 404 would mean the resource (the user) does not exist.

## 12. Schema management: Flyway paused, `ddl-auto=update`

What: Flyway is disabled until later; Hibernate updates the schema. `role` changed from a Postgres named enum to `@Enumerated(STRING)` varchar(20) with a CHECK constraint.

Why: the named enum type only existed through an old migration, so with Flyway off a fresh database crashed on boot (`type "user_role" does not exist`). Varchar plus CHECK keeps integrity and works with any schema tool; adding a role is a constraint change, not `ALTER TYPE`.

Trade-off: `ddl-auto=update` never drops or renames columns and gives no reviewable history. It is fine for local development and not acceptable for production.

Follow-ups:
- How would you re-introduce Flyway on an existing database? Generate a baseline migration from the current schema, run with `baselineOnMigrate` so existing databases are marked at V1 without re-running it, and switch Hibernate to `validate`.
- Why not store the enum ordinal? Reordering or inserting an enum constant would silently change the meaning of existing rows. Strings are stable.

## 13. Testing strategy

What: 109 tests (User 53, Order 51, Notification 5).
- Unit tests with Mockito for services (pricing, state machine, order placement, cancel, default address rules).
- `@WebMvcTest` slices that import the real `SecurityConfig` and real `JwtService`, so role and ownership rules are tested with real tokens, not mocked away.
- `MockRestServiceServer` for clients (token relay, notification failures swallowed).
- One H2 integration test in OrderService.

Gap: H2 is not PostgreSQL; it could not catch the `user_role` enum bug. Next: Testcontainers PostgreSQL and MongoDB.

Follow-ups:
- Why test security with the real config? A test that disables security proves nothing about who can call what, and access rules are the most expensive bugs here.
- Unit vs integration test balance? Many fast unit and slice tests for logic and rules; a few real-database integration tests for wiring and SQL.
- How do you test that a notification failure does not break an order? `NotificationClientTest` makes the mock server return 500 or throw a timeout and asserts no exception escapes; manually, stop NotificationService and place an order.

## 14. Secrets and git hygiene

What: all secrets come from environment variables (`.env`, gitignored, with a committed `.env.example`). Early local commits contained real OAuth client secrets; they were never pushed, and the history is rewritten before pushing.

Follow-ups:
- If a secret had been pushed? Rotate it first (assume it is compromised the moment it is public), then rewrite history; rewriting alone is not enough because clones and caches keep it.
- How in production? A secret manager (AWS Secrets Manager, Vault, Kubernetes secrets with encryption at rest), injected at runtime, never baked into images.
- `passwordHash` in API responses? It was serialized once; now `@JsonIgnore`. Passwords are BCrypt hashes (salted, deliberately slow).

## 15. Known gaps (say these before the interviewer finds them)

- No refresh tokens or revocation; 24 h access tokens.
- Synchronous REST between services, no circuit breaker yet (Edition 9), no async events yet (Edition 7).
- No optimistic locking on orders.
- Drivers can read all orders (no assignment model).
- H2 tests instead of Testcontainers.
- Single-default address enforced in code only.
- No API gateway or rate limiting (Edition 9).
