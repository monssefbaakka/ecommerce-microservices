# E-Commerce Platform

[![CI](https://github.com/monssefbaakka/ecommerce-microservices/actions/workflows/ci.yml/badge.svg?branch=main&event=push)](https://github.com/monssefbaakka/ecommerce-microservices/actions/workflows/ci.yml?query=branch%3Amain+event%3Apush)
[![Java](https://img.shields.io/badge/dynamic/xml?url=https%3A%2F%2Fraw.githubusercontent.com%2Fmonssefbaakka%2Fecommerce-microservices%2Fmain%2Fservices%2Forder-service%2Fpom.xml&query=%2F%2F%2A%5Blocal-name%28%29%3D%27java.version%27%5D&label=Java&logo=openjdk&logoColor=white&color=ED8B00)](services/order-service/pom.xml)
[![Spring Boot](https://img.shields.io/badge/dynamic/xml?url=https%3A%2F%2Fraw.githubusercontent.com%2Fmonssefbaakka%2Fecommerce-microservices%2Fmain%2Fservices%2Forder-service%2Fpom.xml&query=%2F%2A%5Blocal-name%28%29%3D%27project%27%5D%2F%2A%5Blocal-name%28%29%3D%27parent%27%5D%2F%2A%5Blocal-name%28%29%3D%27version%27%5D&label=Spring%20Boot&logo=springboot&logoColor=white&color=6DB33F)](services/order-service/pom.xml)
[![Spring Cloud](https://img.shields.io/badge/dynamic/xml?url=https%3A%2F%2Fraw.githubusercontent.com%2Fmonssefbaakka%2Fecommerce-microservices%2Fmain%2Fservices%2Fapi-gateway%2Fpom.xml&query=%2F%2F%2A%5Blocal-name%28%29%3D%27spring-cloud.version%27%5D&label=Spring%20Cloud&logo=spring&logoColor=white&color=6DB33F)](services/api-gateway/pom.xml)
[![Docker images](https://img.shields.io/badge/images-ghcr.io-2496ED?logo=docker&logoColor=white)](docs/ci.md#published-images)
[![License](https://img.shields.io/github/license/monssefbaakka/ecommerce-microservices)](LICENSE)

An e-commerce backend split into Spring Boot microservices (auth, catalog, cart and orders, payments,
notifications) behind an API gateway, talking over HTTP and RabbitMQ events, with a small React shop on top.
Every merge to `main` is tested and packaged as Docker images, ready to be deployed to a server behind HTTPS;
each request can be followed across the services in Zipkin and Grafana.

![From the catalog to a paid order, then the trace of that payment in Zipkin](docs/images/order-to-trace.gif)

```mermaid
flowchart LR
    browser([Browser]) -- HTTPS --> caddy["Caddy"]
    caddy -- "pages" --> frontend["React shop"]
    caddy -- "/api/**" --> gateway["API gateway"]
    gateway --> auth["auth-service"]
    gateway --> product["product-service"]
    gateway --> order["order-service"]
    gateway --> payment["payment-service"]
    gateway --> hr["hr-service"]
    gateway --> sync["hr-sync-service"]
    sync -- "Feign + circuit breaker<br/>upsert employees" --> hr
    sync <-- "OData v2" --> sap[("SAP SuccessFactors<br/>(WireMock locally)")]
    order -- "Feign + circuit breaker<br/>reserve stock" --> product
    payment -- "Feign + circuit breaker<br/>read the order" --> order
    gateway -. "finds the services" .-> eureka["Eureka"]
    order <-.->|"events (outbox)"| rabbit{{"RabbitMQ"}}
    payment <-.->|"events (outbox)"| rabbit
    hr -.->|"leave.approved, payroll.generated,<br/>employee.created, employee.terminated (outbox)"| rabbit
    rabbit -. "order.cancelled" .-> product
    rabbit -. "events" .-> notification["notification-service"]
    rabbit -. "employee.created" .-> sync
    auth --> authdb[(auth_db)]
    product --> productdb[(product_db)]
    order --> orderdb[(order_db)]
    payment --> paymentdb[(payment_db)]
    notification --> notificationdb[(notification_db)]
    hr --> hrdb[(hr_db)]
    sync --> syncdb[(hr_sync_db)]
    sync --> redis[(Redis)]
```

## Services

| Service | Role | Port | Database |
|---|---|---|---|
| [discovery-server](services/discovery-server) | Eureka registry: each service registers, the gateway and Prometheus find them there | 8761 | none |
| [api-gateway](services/api-gateway) | Spring Cloud Gateway: routes `/api/**` to the services, timeouts, one trace per request | 8090 | none |
| [auth-service](services/auth-service) | Registration, login, RS256 JWT, roles `USER`, `ADMIN`, `EMPLOYEE`, `MANAGER` and `HR_ADMIN` | 8081 | `auth_db` |
| [product-service](services/product-service) | Categories and products, stock reservations for the orders | 8082 | `product_db` |
| [order-service](services/order-service) | Cart, orders, expiry of unpaid orders | 8083 | `order_db` |
| [payment-service](services/payment-service) | Simulated card payments, refunds | 8084 | `payment_db` |
| [notification-service](services/notification-service) | Emails on the order, payment, approved leave, payslip, new employee and departure events (Mailpit locally) | 8085 | `notification_db` |
| [hr-service](services/hr-service) | HR module, in progress: departments, positions, employees and their contracts, leave requests and balances, attendance, payroll, by role (`EMPLOYEE`, `MANAGER`, `HR_ADMIN`) | 8086 | `hr_db` |
| [hr-sync-service](services/hr-sync-service) | SAP SuccessFactors sync: nightly import of the employees into hr-service, new hires sent to SAP, sync log ([details](docs/sap-integration.md)) | 8087 | `hr_sync_db`, Redis |

Each service is its own Maven project with its own Dockerfile and `/actuator/health`; a service with a database
owns its Flyway migrations, and no service reads another one's database. auth, product, order and payment
service each serve their Swagger UI on `/swagger-ui.html`.

## Highlights

- **A database per service.** Each service logs in with its own PostgreSQL role, which cannot connect to another
  database (CI checks it), and no foreign key crosses two databases: the owner is asked over HTTP. Schemas are versioned with Flyway and validated by Hibernate at startup; CI rejects a pull
  request that edits a migration already on `main`.
- **Resilient calls between services.** OpenFeign clients behind a Resilience4j circuit breaker and retries. A
  write is only sent again when it is idempotent: a stock reservation has an id, its units are taken once. No
  database transaction stays open during a call: a slow product-service never blocks the rest of order-service. When
  it is down, the cart is still shown from the last known prices, while ordering waits for fresh data
  ([ADR 0002](docs/adr/0002-circuit-breaker-and-retries-around-feign-calls.md),
  [ADR 0003](docs/adr/0003-fallback-for-the-cart-only.md),
  [ADR 0009](docs/adr/0009-short-transactions-and-retried-idempotent-writes.md)).
- **Events with a transactional outbox.** order-service, payment-service and hr-service write their events in the same
  transaction as the change, then publish them to RabbitMQ. Each event is handled once (`processed_events`) and
  ends in a dead letter queue after 5 failures. A payment of an order cancelled meanwhile is refunded, and jobs
  give back stock a failed order left reserved and settle payments a crash left half done.
- **Concurrency handled in the database.** Stock is reserved all-or-nothing under a row lock
  (`SELECT ... FOR UPDATE`): two customers cannot buy the last unit. A double click on "pay" is serialized by a
  PostgreSQL advisory lock. If an order cannot be saved after its stock was reserved, the stock is given back.
- **Security in depth.** Each service checks the JWT itself, without a database call. `/internal/**` endpoints
  are not routed by the gateway and only accept short-lived `SERVICE` tokens. The services have no default signing key.
  Four Docker networks: the public gateway cannot even resolve the PostgreSQL host.
- **Observability.** One trace per request across the gateway and the services (Micrometer Tracing, Zipkin),
  metrics scraped by Prometheus through Eureka, a provisioned Grafana dashboard, business counters (orders,
  payments, cart fallbacks).
- **Tests that hit real infrastructure.** About 13 000 lines of tests for 6 000 lines of code: PostgreSQL in
  Testcontainers, WireMock fake services for the Feign clients (timeouts, dropped connections, circuit breaker
  opening and closing), concurrent orders racing for the same stock. On top, an
  [end-to-end test](docs/development.md#end-to-end-test) buys through the gateway of the whole stack.
- **CI/CD.** Every pull request builds and tests every service and the frontend, then builds each Docker image
  and checks it runs as non-root with a health check and has no critical vulnerability left unfixed, then starts the whole stack with Docker Compose and runs the
  end-to-end test on it. `main` publishes the images to GitHub Container Registry. Once
  a server is configured ([deployment](docs/deployment.md)), the exact tested commit is deployed there over SSH, and
  rolled back if a container never becomes healthy; without one, that job is skipped.

**Known limits.** The card is simulated: no bank is called, and a refund is only recorded. The whole stack runs
on a single server ([ADR 0004](docs/adr/0004-deploy-on-a-single-server-with-docker-compose.md)): no replica, no
failover.

## Screenshots

Taken on the local stack, with the demo data and generated traffic.

| The shop | One payment across three services (Zipkin) |
|---|---|
| [![Catalog of the shop](docs/images/shop.png)](docs/images/shop.png) | [![Trace of a payment: gateway, payment-service, order-service](docs/images/zipkin-trace.png)](docs/images/zipkin-trace.png) |

<details>
<summary>The Grafana dashboard: traffic, latency, calls between services, orders and payments</summary>

![Grafana dashboard](docs/images/grafana-dashboard.png)

</details>

## Tech stack

| Area | Technology |
|---|---|
| Language, framework | Java 21, Spring Boot 4.1 (Spring Framework 7, Hibernate 7), Spring Web MVC, Spring Data JPA, Bean Validation, MapStruct |
| Microservices | Spring Cloud 2025.1: Eureka, Spring Cloud Gateway, LoadBalancer, OpenFeign; Resilience4j 2.4 |
| Messaging | RabbitMQ 4.1 (Spring AMQP), transactional outbox, dead letter queues |
| Security | Spring Security, JWT (jjwt, RS256), BCrypt |
| Database | PostgreSQL 16, one database per service, Flyway |
| Tests | JUnit 5, Mockito, MockMvc, Testcontainers 2, WireMock, JaCoCo; Vitest for the frontend |
| Observability | Spring Boot Actuator, Micrometer, Micrometer Tracing (Brave) and Zipkin, Prometheus, Alertmanager, Grafana |
| Frontend | React 19, TypeScript, Vite, React Router, served by nginx |
| Delivery | Docker, Docker Compose, GitHub Actions, GitHub Container Registry, Caddy (HTTPS, Let's Encrypt) |
| API docs | OpenAPI 3 / Swagger UI on each service |

## Quick start

Only Docker is needed:

```bash
docker compose -f infra/docker-compose.yml --profile app up -d --build --wait
```

| URL | What |
|---|---|
| http://localhost:3000 | The shop |
| http://localhost:8090 | The API, through the gateway ([API reference](docs/api.md), [ready-to-run requests](docs/requests.http)) |
| http://localhost:3001 | Grafana (`admin` / `admin`), the overview dashboard and the traces |
| http://localhost:9411 | Zipkin |
| http://localhost:8761 | Eureka dashboard |
| http://localhost:15672 | RabbitMQ management (`ecommerce` / `ecommerce`) |
| http://localhost:8025 | Mailpit, the emails sent by notification-service and the alerts |
| http://localhost:9093 | Alertmanager, the alerts of Prometheus |

The catalog starts with 20 demo products. Log in with `demo@example.com` / `demo-password` to order.

To get an `ADMIN` account (catalog admin page), copy `infra/.env.example` to `infra/.env` and set `ADMIN_EMAIL`
and `ADMIN_PASSWORD` before starting. Card numbers ending in `0002` are declined, any other 16 digits are
accepted. To skip the build, the images published by the CI can be pulled instead; to run a service from your IDE
or run the tests, see [development](docs/development.md).

## Documentation

| Document | What is in it |
|---|---|
| [Architecture](docs/architecture.md) | Containers and networks, data ownership, an order and its payment across the services, what can fail and how, security model, pipeline from a commit to the server |
| [Decisions (ADRs)](docs/adr/README.md) | Why OpenFeign, the circuit breaker and retry rules, the cart-only fallback, one server with Compose, Flyway, the observability stack, retiring the first application, RS256 tokens |
| [Services](docs/services.md) | Routes, calls between services, circuit breaker, retries, timeouts, fallback |
| [API reference](docs/api.md) | Every endpoint with its codes, roles, error format, Actuator and metrics |
| [Database](docs/database.md) | The tables of each database, Flyway migrations |
| [Development](docs/development.md) | Running the stack or one service, tests, frontend, project structure |
| [CI](docs/ci.md) | What each job checks, the published images and their tags |
| [Deployment](docs/deployment.md) | Setting up the server, the first deploy, roll back, backups |
| [Observability](docs/observability.md) | Following a request in Zipkin, Prometheus, the alerts, the Grafana dashboard |
| [Dead letter queues](docs/dead-letter-queues.md) | An event no service could handle: finding why, replaying it |
| [Contracts](contracts/README.md) | What the services rely on in each other, checked by the tests of both sides |

## Roadmap

Each phase is tracked as GitHub issues and delivered through its own branch and pull request.

| Phase | What it delivered | Status |
|---|---|---|
| 1 to 3 | Catalog (categories, products, paging, search), registration and JWT login with `USER` / `ADMIN` roles, cart and orders with stock checks | Done |
| 4 | Unit and integration tests, Docker images, health checks | Done |
| 5 | Eureka, API gateway, one service and one database per domain: auth, product, order, payment | Done |
| 6 | OpenFeign between services behind a Resilience4j circuit breaker and retries, cart fallback, metrics | Done |
| 7 | GitHub Actions: build and test every service, images published to GitHub Container Registry | Done |
| 8 | Deployment on a server behind Caddy and HTTPS, React shop, Flyway, Zipkin, Prometheus and Grafana | Done |
| 9 | Events through a transactional outbox to RabbitMQ, notification-service, one PostgreSQL role per service, RS256 user tokens ([ADR 0008](docs/adr/0008-rs256-user-tokens-and-a-separate-service-key.md)) | Done |
| 10 | HR module (`hr-service`, its own `hr_db`, routed on `/api/hr/**`, for `EMPLOYEE` accounts) and SAP SuccessFactors integration | In progress: `hr-service` skeleton, `hr_db`, the `/api/hr/**` route and the HR roles; Core HR (departments, positions, employees, contracts); leaves (types, yearly balances, requests counted in working days with configurable Moroccan holidays, approval by the direct manager, `leave.approved`); attendance (check-in and check-out, lateness and overtime, history, monthly summary, availability of an employee); simplified Moroccan payroll (CNSS, AMO, professional expenses, IR with configurable rates to check, payslip PDF, `payroll.generated`); onboarding and offboarding checklists made on arrival and departure, `employee.created` and `employee.terminated` with a versioned payload; `hr-sync-service` and SAP SuccessFactors (OData v2, OAuth2 SAML bearer): nightly and manual import of the employees, new hires created in SAP, Redis cache of the reference data, sync log, WireMock profile |

The code of phases 1 to 4 was split into the services in phase 5
([ADR 0007](docs/adr/0007-retire-the-first-application.md)).

## License

MIT
