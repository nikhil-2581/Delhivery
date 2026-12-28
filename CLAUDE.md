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
- 2 Tests (unit, MockMvc, integration with H2): done at the time, needs re-verification after editions 4 and 5
- 3 PostgreSQL + MongoDB + Flyway + Docker Compose: done
- 4 JWT security and roles: done
- 5 OAuth2 login (Google, GitHub) with profile completion: code written, NOT verified end to end
  - New OAuth2 user -> 202 `PROFILE_INCOMPLETE` -> `POST /auth/oauth2/complete-profile` (name, phone) -> JWT. Existing user -> JWT directly.
- 6 Docker per service, Compose orchestration, LocalStack (S3, SQS): not started
- 7 Kafka events (ORDER_CREATED, ORDER_COMPLETED, tracking-service location updates): not started
- 8 Observability (JSON logs/ELK, Prometheus + Grafana, OpenTelemetry + Jaeger): not started
- 9 Kubernetes (minikube or k3s), API gateway, Resilience4j, rate limiting: not started
- 10 Optional: WebSocket tracking, GraphQL gateway, Redis, Elasticsearch search

Rule: do not start the next edition until the current one is stable and its tests pass.

## Known problems to fix first

- Flyway is currently disabled and `spring.jpa.hibernate.ddl-auto=update` is used while building. The Flyway migrations V1-V5 are out of sync with the entities (for example `profile_complete` is missing from V5). Plan: once the schema is stable, write one clean baseline migration, then re-enable Flyway with `ddl-auto=validate`.
- Migration files were once nested under an extra `resources/` folder. Confirm they live at `src/main/resources/db/migration`.
- Tests were fixed for editions 2-4 but are likely stale after OAuth2 (entity constructors changed). `@WebMvcTest` tests need `@MockBean JwtService` and `@MockBean JwtAuthFilter`, plus `@WithMockUser(roles = ...)` on secured endpoints.
- `SecurityConfig` in UserService has session handling that conflicts between STATELESS and the OAuth2 redirect flow. Review it.
- Secrets (`jwt.secret`, Google and GitHub client secrets, DB passwords) must not be committed. Move them to environment variables or an untracked properties file.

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
