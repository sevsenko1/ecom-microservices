# ecom-microservices

E-commerce microservices built while following a Spring Boot / Spring Cloud course.
Spring Boot 3.4.4, Java 21, Spring Cloud 2024.0.x. Each service is a standalone Maven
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

gateway, user, product and order import their config from the config server
(`spring.config.import`). Their own `application.yml` only holds the app name.

## Infrastructure

- `docker-compose.yml` (root): PostgreSQL, pgAdmin, Keycloak (host port 8443 → 8080), MongoDB,
  Zookeeper, Kafka. RabbitMQ is commented out. Redis and Zipkin are not in it.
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
| `EUREKA_SERVER_URL` | gateway (Eureka dashboard routes) | `http://localhost:8761` |
| `DB_HOST`, `DB_PORT`, `DB_USER`, `DB_PASSWORD` | product, order | `localhost`, `5432`, –, – |
| `MONGO_URI` | user | – |
| `KAFKA_BROKERS` | order, notification | `localhost:9092` |
| `RABBITMQ_HOST`, `RABBITMQ_PORT`, `RABBITMQ_USERNAME`, `RABBITMQ_PASSWORD`, `RABBITMQ_VHOST` | configserver, user, product | `localhost`, `5672`, `guest`, `guest`, `guest` |
| `REDIS_HOST`, `REDIS_PORT` | gateway | `localhost`, `6379` |
| `KEYCLOAK_ISSUER_URI` | gateway | `http://localhost:8443/realms/ecom-app` |
| `KEYCLOAK_URL` | user | `http://localhost:8443` |
| `ZIPKIN_URL` | gateway, user, product, order | `http://localhost:9411/api/v2/spans` |

The config server reads configs from the classpath, so editing a file under `config/` needs
a configserver rebuild. To edit them live during local development, start the config server
with `CONFIG_SEARCH_LOCATIONS=file:///<path to repo>/configserver/src/main/resources/config/`.

## Build

```
cd <service> && ./mvnw -DskipTests package
```

Tests are only the generated `contextLoads` tests, and they need the infrastructure running.

## Conventions

- Commit messages: conventional commits (`feat(scope): ...`, `chore: ...`).
- Work on feature branches and merge to `main` through pull requests.
- `logs/` and `**/.data/` are ignored; do not commit logs or local data.
