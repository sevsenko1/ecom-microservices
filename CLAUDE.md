# ecom-microservices

E-commerce microservices built while following a Spring Boot / Spring Cloud course.
Spring Boot 3.5.16, Java 21, Spring Cloud 2025.0.x. Each service is a standalone Maven
project with its own `mvnw` (there is no parent POM).

## Services

| Service | Port | Purpose | Talks to |
|---|---|---|---|
| configserver | 8888 | Spring Cloud Config, `native` profile. Service configs live in `configserver/src/main/resources/config/<app>.yml` | RabbitMQ (Cloud Bus) |
| eureka | 8761 | Service registry | – |
| gateway | 8080 | Spring Cloud Gateway. Routes are in `GatewayConfig.java` (not YAML); JWT resource server, Redis rate limiter, Resilience4j circuit breaker | Keycloak, Redis, Eureka |
| user | 8082 | Users in MongoDB; registers users and assigns roles through the Keycloak Admin API (`KeyCloakAdminService`) | MongoDB, Keycloak, RabbitMQ |
| product | 8081 | Products in PostgreSQL | PostgreSQL, RabbitMQ |
| order | 8083 | Cart and orders. Calls user/product through `@LoadBalanced` RestClient + HTTP interfaces; publishes `OrderCreatedEvent` to Kafka (`createOrder-out-0` → `order.exchange`) | PostgreSQL, Kafka, Eureka |
| notification | 8084 | Consumes `order.exchange` from Kafka (`orderCreated` function). Does not use the config server | Kafka |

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
(`spring.config.import`). Their own `application.yml` only holds the app name.

## Infrastructure

- `docker-compose.yml` (root): PostgreSQL, pgAdmin, Keycloak (host port 8443 → 8080), MongoDB,
  Zookeeper, Kafka, RabbitMQ (management UI on 15672), Redis, Zipkin (UI on 9411).
- `additionals/evaluate-loki`, `additionals/evaluate-prometheus`: observability stacks (Loki, Prometheus, Grafana).
- `additionals/keycloak/keycloak-backup`: Keycloak realm backup (`ecom-app`).

## Environment variables

Every address has a `localhost` default so the services still run on the host as before.
Set these to container names when running in Docker.

| Variable | Used by | Default |
|---|---|---|
| `CONFIG_SERVER_URL` | gateway, user, product, order | `http://localhost:8888` |
| `CONFIG_SEARCH_LOCATIONS` | configserver | `classpath:/config/` |
| `EUREKA_URL` | gateway, user, product, order | `http://localhost:8761/eureka/` |
| `DB_HOST`, `DB_PORT`, `DB_USER`, `DB_PASSWORD` | product, order | `localhost`, `5432`, –, – |
| `MONGO_URI` | user | – |
| `KAFKA_BROKERS` | order, notification | `localhost:9092` |
| `RABBITMQ_HOST`, `RABBITMQ_PORT`, `RABBITMQ_USERNAME`, `RABBITMQ_PASSWORD`, `RABBITMQ_VHOST` | configserver, user, product | `localhost`, `5672`, `guest`, `guest`, `/` |
| `REDIS_HOST`, `REDIS_PORT` | gateway | `localhost`, `6379` |
| `KEYCLOAK_ISSUER_URI` | gateway | `http://localhost:8443/realms/ecom-app` |
| `KEYCLOAK_JWK_SET_URI` | gateway | `http://localhost:8443/realms/ecom-app/protocol/openid-connect/certs` |
| `KEYCLOAK_URL` | user | `http://localhost:8443` |
| `KEYCLOAK_ADMIN_USERNAME`, `KEYCLOAK_ADMIN_PASSWORD` | user (Keycloak Admin API) | – (set in `user/.env`) |
| `ZIPKIN_URL` | gateway, user, product, order | `http://localhost:9411/api/v2/spans` |

The config server reads configs from the classpath, so editing a file under `config/` needs
a configserver rebuild. To edit them live during local development, start the config server
with `CONFIG_SEARCH_LOCATIONS=file:///<path to repo>/configserver/src/main/resources/config/`.

## Running

- Infrastructure only (run the services from the IDE): `docker compose up -d`
- Everything in Docker: `docker compose --profile app up -d --build`
- Smoke test, services started by the script: `./scripts/smoke-test.ps1`
- Smoke test against running services (IDE or Docker): `./scripts/smoke-test.ps1 -NoStart`

Start order matters when running from the IDE: configserver, then eureka, then the rest.
In Docker, compose waits for the configserver and eureka health checks.

Local vs Docker:
- On the host, each service reads `<service>/.env` (gitignored): DB credentials, `MONGO_URI` pointing
  to the Docker MongoDB (`mongodb://localhost:27018/userdb`), and RabbitMQ settings for a cloud RabbitMQ.
- The Docker stack is self-contained: compose `environment` overrides the `.env` RabbitMQ settings with
  the local `rabbitmq` container (guest/guest, vhost `/`), and `user` uses the `mongo` container.
  MongoDB keeps its data in the `mongo_data` volume. It starts empty; the smoke test needs one user in it (seeded as `smoke-test@example.com`).

Security rules (gateway `SecurityConfig`):
- `GET /api/products/**`: `USER` or `PRODUCT`; product create/update/delete: `PRODUCT` only.
- `/api/orders/**`, `/api/cart/**`: `ORDER` or `USER`.
- `/api/users/me` and `POST /api/users`: `USER`. Everything else under `/api/users/**` is closed at the gateway (403);
  order-service and the smoke test call user-service directly.
- `GET /actuator/health` is public; health details need a token.
- Actuator exposure: services `health,info,prometheus`, gateway `health,info`, configserver `health,info,busrefresh`.

Docker notes:
- Every published port is bound to `127.0.0.1`, so nothing is reachable from other machines on the network.
- The Docker MongoDB is published on host port `27018`, because `127.0.0.1:27017` belongs to the MongoDB
  installed on Windows, which the project no longer uses. Containers still use `mongo:27017`.
- Each service has a multi-stage `Dockerfile` (JDK build stage, JRE runtime, layered jar, non-root user).
- Kafka has two listeners: `kafka:29092` for containers, `localhost:9092` for the host.
- The gateway validates tokens against issuer `localhost:8443` (what the browser sees) but fetches
  the signing keys from `keycloak:8080` (`KEYCLOAK_JWK_SET_URI`).

Test data: `postman/ecom-microservices.postman_collection.json` registers a customer, creates products and runs
the order flow through the gateway (OAuth2 with PKCE, client `oauth2-pkce`).

## Build

```
cd <service> && ./mvnw -DskipTests package
```

Tests: unit (Mockito), web layer (`@WebMvcTest`, `@WebFluxTest`) and integration (Testcontainers, Docker must be running).
No test needs the compose stack: the `contextLoads` tests read `configserver/.../config/<app>.yml` directly instead of
asking a config server. Plan and log: `docs/test-plani.md`.
CI (`.github/workflows/ci.yml`) runs `./mvnw verify` for every service on each pull request and on `main`.

## Conventions

- Commit messages: conventional commits (`feat(scope): ...`, `chore: ...`).
- Work on feature branches and merge to `main` through pull requests.
- `logs/` and `**/.data/` are ignored; do not commit logs or local data.
