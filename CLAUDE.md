# ecom-microservices

E-commerce microservices built while following a Spring Boot / Spring Cloud course.
Spring Boot 4.2.1, Java 21, Spring Cloud 2026.0.x. Each service is a standalone Maven
project with its own `mvnw` (there is no parent POM).

## Services

| Service | Port | Purpose | Talks to |
|---|---|---|---|
| configserver | 8888 | Spring Cloud Config, `native` profile. Service configs live in `configserver/src/main/resources/config/<app>.yml` | – |
| eureka | 8761 | Service registry | – |
| gateway | 8080 | Spring Cloud Gateway. Routes are in `GatewayConfig.java` (not YAML); JWT resource server. Redis rate limiter, retry and Resilience4j circuit breaker on the product route only | Keycloak, Redis, Eureka |
| user | 8082 | Users in MongoDB; registers users and assigns roles through the Keycloak Admin API (`KeyCloakAdminService`) | MongoDB, Keycloak |
| product | 8081 | Products in PostgreSQL | PostgreSQL |
| order | 8083 | Cart and orders. Calls user/product through `@LoadBalanced` RestClient + HTTP interfaces; publishes `OrderCreatedEvent` to Kafka (`createOrder-out-0` → `order.exchange`) | PostgreSQL, Kafka, Eureka |
| notification | – | Consumes `order.exchange` from Kafka (`orderCreated` function). No web server, so no HTTP or health endpoint (`server.port: 8084` has no effect). Does not use the config server | Kafka |
| mcp-server | 8085 | MCP server for AI assistants (Spring AI, stateless, `/mcp`). Read-only tools `search_products` and `get_product` in `ShopTools`. Needs a Keycloak token and forwards it to the gateway. No config server, no Eureka. Flow and reasons: `docs/mcp-server.md` | Gateway, Keycloak |

Caller identity: cart and order read the user from the `X-User-ID` header. The gateway
(`UserIdHeaderFilter`) removes any client-sent `X-User-ID` and sets it to the JWT subject,
i.e. the Keycloak user id. The order service looks users up by that id through
`GET /api/users/keycloak/{keycloakId}`, so a user can only order if their MongoDB record has a `keycloakId`.

Stock: when an order is placed, order-service reserves stock through product-service
(`POST /api/products/stock/reserve`, all items or none, 409 if short) before saving the order,
and releases it (`/stock/release`) if saving fails. The cart is locked while the order is placed, so a double click
makes one order. Saving a `Product` never writes its stock (`updatable = false`); restock with
`PATCH /api/products/{id}/stock` and `{"change": 5}`.

gateway, user, product and order import their config from the config server
(`spring.config.import`). Their own `application.yml` only holds the app name and that import; user also sets
`auto-index-creation` there, which the unique index on `User.email` needs.

Timeouts for calls to other services and to Keycloak are `spring.http.clients.*` in the config server files. They only apply
to Spring Boot's own `RestClient.Builder`; `RestClientConfig` in order builds its own and passes them on by hand.

When another service or Keycloak is down, hangs or answers with a 5xx, order and user answer 503
(`ApiExceptionHandler`). `addToCart` first tries three times (`retryBreaker` in `config/order-service.yml`).

Config changes: restart the service to apply them; there is no live refresh.

## Infrastructure

- `docker-compose.yml` (root): PostgreSQL, pgAdmin, Keycloak (host port 8443 → 8080), MongoDB,
  Zookeeper, Kafka, Redis, Zipkin (UI on 9411).
- `additionals/evaluate-loki`, `additionals/evaluate-prometheus`: observability stacks (Loki, Prometheus, Grafana).
- `additionals/keycloak/keycloak-backup`: Keycloak realm backup (`ecom-app`).

## Environment variables

Every address except `MONGO_URI` has a `localhost` default so the services still run on the host as before.
Set these to container names when running in Docker.

| Variable | Used by | Default |
|---|---|---|
| `CONFIG_SERVER_URL` | gateway, user, product, order | `http://localhost:8888` |
| `CONFIG_SEARCH_LOCATIONS` | configserver | `classpath:/config/` |
| `EUREKA_URL` | gateway, user, product, order | `http://localhost:8761/eureka/` |
| `DB_HOST`, `DB_PORT`, `DB_USER`, `DB_PASSWORD` | product, order | `localhost`, `5432`, –, – |
| `MONGO_URI` | user | – |
| `KAFKA_BROKERS` | order, notification | `localhost:9092` |
| `REDIS_HOST`, `REDIS_PORT` | gateway | `localhost`, `6379` |
| `GATEWAY_URL` | mcp-server | `http://localhost:8080` |
| `KEYCLOAK_ISSUER_URI` | gateway, mcp-server | `http://localhost:8443/realms/ecom-app` |
| `KEYCLOAK_JWK_SET_URI` | gateway, mcp-server | `http://localhost:8443/realms/ecom-app/protocol/openid-connect/certs` |
| `KEYCLOAK_URL` | user | `http://localhost:8443` |
| `KEYCLOAK_ADMIN_USERNAME`, `KEYCLOAK_ADMIN_PASSWORD` | user (Keycloak Admin API) | – (set in `user/.env`) |
| `ZIPKIN_URL` | gateway, user, product, order | `http://localhost:9411/api/v2/spans` |

The config server reads configs from the classpath, so editing a file under `config/` needs
a configserver rebuild. To edit them live during local development, start the config server
with `CONFIG_SEARCH_LOCATIONS=file:///<path to repo>/configserver/src/main/resources/config/`.

## First-time setup

Compose does not do these; the commands are in `README.md` ("İlk kurulum"):
- Create `product/.env`, `order/.env` and `user/.env` (see the `.env.example` files).
- Create the PostgreSQL databases `product` and `order`.
- Import the `ecom-app` realm into Keycloak and create the admin user in that realm, not in `master`
  (`KeyCloakAdminService` gets its token from `ecom-app`).
- `keycloak.admin.client-uid` in `config/user-service.yml` is the internal id of the `oauth2-pkce` client. It matches
  the realm export; if the client is recreated, update it.

## Running

- Infrastructure only (run the services from the IDE): `docker compose up -d`
- Everything in Docker: `docker compose --profile app up -d --build`
- Smoke test, services started by the script: `./scripts/smoke-test.ps1`
- Smoke test against running services (IDE or Docker): `./scripts/smoke-test.ps1 -NoStart`

Start order matters when running from the IDE: configserver, then eureka, then the rest.
In Docker, compose waits for the configserver and eureka health checks.

Local vs Docker:
- On the host, settings come from `<service>/.env` (gitignored): DB credentials, `MONGO_URI` pointing
  to the Docker MongoDB (`mongodb://localhost:27018/userdb`).
  Spring does not read these files itself: the IntelliJ run configurations and the smoke test script load them.
  A plain `./mvnw spring-boot:run` starts without them.
- The Docker stack is self-contained: compose `environment` overrides the addresses from `.env`, and `user` uses the `mongo` container.
  MongoDB keeps its data in the `mongo_data` volume. It starts empty; the smoke test needs at least one user
  with a `keycloakId` in it. Nothing seeds one: register it with the Postman collection or `POST /api/users` on port 8082.

Security rules (gateway `SecurityConfig`):
- Roles are Keycloak client roles, read from the token claim `resource_access.oauth2-pkce.roles`.
  The `role` field in MongoDB (`UserRole`) does not authorize anything.
- Only the gateway checks tokens. user, product and order have no Spring Security and trust `X-User-ID`,
  so anyone who can reach their ports directly can act as any user.
- `GET /api/products/**`: `USER` or `PRODUCT`; product create/update/delete: `PRODUCT` only.
- `/api/orders/**`, `/api/cart/**`: `ORDER` or `USER`.
- `POST /api/users` (registration) is public. `/api/users/me`: `USER`. Everything else under `/api/users/**` is closed at the gateway (403);
  order-service and the smoke test call user-service directly.
- `GET /actuator/health` is public; health details need a token.
- Swagger UI (`/swagger-ui.html`) and the API descriptions it shows are public. The gateway routes `/docs/{product,user,order}` to
  `/v3/api-docs` of each service (`OpenApiConfig`). Mark endpoints that customers cannot call with `@Hidden`.
  Its sign-in needs `http://localhost:8080` in the redirect URIs and web origins of the `oauth2-pkce` client; the realm export has both.
- Actuator exposure: services `health,info,prometheus`, gateway `health,info`, configserver `health,info`.

Docker notes:
- Every port in the root `docker-compose.yml` is bound to `127.0.0.1`, so nothing there is reachable from other machines.
  The `additionals/evaluate-*` stacks are not: they publish Grafana (anonymous admin), MinIO and Loki on all interfaces.
- The Docker MongoDB is published on host port `27018`, because `127.0.0.1:27017` belongs to the MongoDB
  installed on Windows, which the project no longer uses. Containers still use `mongo:27017`.
- Each service has a multi-stage `Dockerfile` (JDK build stage, JRE runtime, layered jar, non-root user).
- Kafka has two listeners: `kafka:29092` for containers, `localhost:9092` for the host.
- The gateway validates tokens against issuer `localhost:8443` (what the browser sees) but fetches
  the signing keys from `keycloak:8080` (`KEYCLOAK_JWK_SET_URI`).

Test data: `postman/ecom-microservices.postman_collection.json` registers a customer and creates products
directly on user (8082) and product (8081), then runs the order flow through the gateway (OAuth2 with PKCE, client `oauth2-pkce`).

## Known limits

Do not assume these work; the full list is in `TODO.md` and `docs/proje-kontrolu.md`.
- Registration is public but has no rate limit and no email verification.
- Stock is reserved while the cart is locked in a transaction.
- If releasing stock fails it is only logged. If the reserve call times out after product-service took the stock, it is not released.
- `OrderCreatedEvent` is sent after the commit, without an outbox: a crash in between loses it.
- The schema is managed by `ddl-auto: update`; there are no migrations.
- mcp-server passes the caller's token on as it is; Keycloak token exchange would be the right way.
- In order only `@Retry` on `addToCart` guards calls to other services; there is no circuit breaker.

## Build and test

```
cd <service>
./mvnw -DskipTests package              # build only
./mvnw verify                           # build and all tests, same as CI
./mvnw test "-Dtest=OrderServiceTest"   # one test class
```

On Windows PowerShell use `.\mvnw.cmd`.

Tests: unit (Mockito), web layer (`@WebMvcTest`, `@WebFluxTest`) and integration (Testcontainers, Docker must be running).
No test needs the compose stack: the `contextLoads` tests read `configserver/.../config/<app>.yml` directly instead of
asking a config server. Plan and log: `docs/test-plani.md`.
CI (`.github/workflows/ci.yml`) runs `./mvnw verify` for every service on each pull request and on `main`.

## Conventions

- Commit messages: conventional commits (`feat(scope): ...`, `chore: ...`).
- Work on feature branches and merge to `main` through pull requests.
- `logs/` and `**/.data/` are ignored; do not commit logs or local data.
- Some classes are copied between services; change both copies together: `OrderCreatedEvent`, `OrderItemDTO`,
  `OrderStatus` (order, notification) and `StockItem` (order, product).
- `.idea/` is ignored by git.
