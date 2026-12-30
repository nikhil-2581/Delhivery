# Delihvery: food delivery microservices

Learning and portfolio project, built edition by edition. Owner: Nikhil (Java full stack, ~3 YOE). The goal is a production-grade distributed system and the ability to defend every design decision in an interview. When you make a design choice, explain the reasoning briefly.

## Services (monorepo, one Maven project per service, base package `com.cryptic`)

| Folder | Port | Storage | Role |
|---|---|---|---|
| UserService | 8081 | PostgreSQL `userdb` | Registration, login, JWT issuing, OAuth2 (Google, GitHub), profiles, addresses |
| OrderService | 8082 | PostgreSQL `orderdb` | Orders, pricing, coupons, status lifecycle |
| NotificationService | 8083 | MongoDB | Email/SMS stub, stores notification logs |

Tech: Java 21, Spring Boot 3.2.5, Spring Data JPA, Spring Security, jjwt 0.12.6, Flyway, Docker Compose, JUnit 5, Mockito, MockMvc.
IDE: IntelliJ IDEA on macOS. Check `docker-compose.yml` for the real host ports (the Postgres host port may not be 5432).

## Architecture rules (do not break these)

1. Database per service. A service never reads another service's database. Cross-service data goes through REST.
2. No shared model libraries. OrderService keeps its own plain mirror DTOs (`UserProfile`, `Address`, `FoodPreferences`) for deserializing UserService responses. Never add a Maven dependency from one service on another.
3. JWT is stateless. UserService issues tokens. OrderService validates them locally with the same `jwt.secret`. No call back to UserService.
4. Roles: CUSTOMER (place orders), DRIVER (update order status), ADMIN (everything). Spring authority is `ROLE_` + role.
5. NotificationService is internal only and deliberately unsecured. Notification failures must never break or roll back an order.
6. Order status machine (enforced in `OrderStatusService`): PLACED -> CONFIRMED -> PREPARING -> OUT_FOR_DELIVERY -> DELIVERED. CANCELLED only from PLACED or CONFIRMED.
7. External calls go through client classes (`UserClient`, `NotificationClient`) so they can be mocked.

## Edition status

- 1 Basic REST microservices: done
- 1.5 Domain modelling (lifecycle, pricing, addresses, notification stub): done
- 2 Tests (unit, MockMvc, integration with H2): re-verified 2026-12-30, all three services green
- 3 PostgreSQL + MongoDB + Flyway + Docker Compose: done
- 4 JWT security and roles: done
- 5 OAuth2 login (Google, GitHub) with profile completion: code complete 2026-12-30 (109 tests green: User 53, Order 51, Notification 5). Manual NEW rows in testing.md passed 2026-12-30; history scrubbed. Ready to push `ownership-fix`.
  - New OAuth2 user -> 202 `PROFILE_INCOMPLETE` -> `POST /auth/oauth2/complete-profile` (profileToken, name, phone in the body) -> JWT. Existing user -> JWT directly.
  - Also done 2026-12-30: customer self-cancel `POST /orders/{id}/cancel`, OrderService returns 401 (not 403) without a token, RestTemplate timeouts (2s/3s), NotificationService tests and input validation, config cleanup.
- 6 Docker per service, Compose orchestration, LocalStack (S3, SQS): not started
- 7 Kafka events (ORDER_CREATED, ORDER_COMPLETED, tracking-service location updates): not started
- 8 Observability (JSON logs/ELK, Prometheus + Grafana, OpenTelemetry + Jaeger): not started
- 9 Kubernetes (minikube or k3s), API gateway, Resilience4j, rate limiting: not started
- 10 Optional: WebSocket tracking, GraphQL gateway, Redis, Elasticsearch search

Rule: do not start the next edition until the current one is stable and its tests pass.

## Known problems to fix first

- Edition 6 prerequisite: no service POM declares `spring-boot-maven-plugin`, so `mvn package` builds a non-executable jar. Add it before writing Dockerfiles.
- DECISION (2026-12-28): Flyway is paused until the very last edition (and only if needed). Services run with `spring.flyway.enabled=false` and `ddl-auto=update`. The V1-V5 files are stale and ignored; do not edit them. `role` is now a plain `@Enumerated(STRING)` varchar(20) (fixed 2026-12-30, local column converted, fresh-database boot verified).
- BLOCKERS before starting Edition 6 (do not skip):
  1. DONE (2026-12-29): ownership. Access tokens carry a signed `uid` claim (required by both services). `POST /orders` takes no `userId`; the owner comes from `GET /users/me`. `/users/{id}` and its addresses are self or ADMIN; `GET /users/{id}/contact` is DRIVER/ADMIN; `GET /orders/{id}` is owner, DRIVER or ADMIN; `GET /orders/user/{userId}` is self or ADMIN.
  2. DONE (2026-12-30): `POST /users/me/addresses` (201) and `GET /users/me/addresses`. The first address becomes the default; a new default demotes the old one in the same transaction.
  3. DONE (2026-12-30): history scrubbed on `ownership-fix`. Only 2 local commits held real credentials (`edition 5` in application.properties, and a tracked `.env`); they were squashed into one clean commit on top of origin/main. Files unchanged, scan clean, branch fast-forwards origin/main. `main`, `backup-before-secret-cleanup` and `backup-ownership-fix-pre-scrub` still contain the old commits: never push them; delete them once the push is done.
- Secrets live in environment variables (`.env`, gitignored; template in `.env.example`): `JWT_SECRET`, `DB_PASSWORD`, `MONGO_PASSWORD`, Google and GitHub client ids/secrets. IntelliJ run configurations must load `.env`. Never commit real values.

## Working agreement

- Start every task by reading the repo and `git log`, then summarize what exists versus this file before changing anything.
- Plan first, get approval, then build one edition at a time in small commits.
- Run `mvn test` in each affected service before calling anything done.
- Ask before destructive commands: `docker compose down -v`, deleting migrations, force pushes.
- Prefer new Flyway migrations over editing old ones once Flyway is re-enabled.
- Keep explanations short and interview-oriented: what, why, trade-offs.

## Run locally

1. `docker compose up -d` from the repo root (Postgres + Mongo), then `docker compose ps`.
2. Start UserService, then OrderService, then NotificationService.
3. Test with Postman or Bruno, not curl. Login returns a token; send it as `Authorization: Bearer <token>`.
