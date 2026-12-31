# Architecture

How the platform fits together once every phase is done: what runs where, who talks to whom, how a request
crosses the stack, how it is secured and how a commit reaches the server. The [API reference](api.md) and the
[development guide](development.md) hold the endpoints and the commands; the decisions behind the design are in
[adr/](adr/README.md).

## System overview

A browser only ever talks to Caddy. Caddy sends `/api/**` to the gateway and every other path to the
frontend. The gateway finds the services through Eureka and forwards each request to the one owning the
route. Each service owns its own database in a single PostgreSQL instance.

```mermaid
flowchart LR
    browser([Browser])

    subgraph server["Linux server: Docker Compose"]
        caddy["Caddy :80 / :443<br/>HTTPS, Let's Encrypt"]

        subgraph edge["network: edge"]
            frontend["frontend :8080<br/>nginx + React build"]
        end

        subgraph backend["network: backend"]
            gateway["api-gateway :8090<br/>Spring Cloud Gateway"]
            eureka["discovery-server :8761<br/>Eureka"]
            auth["auth-service :8081"]
            product["product-service :8082"]
            order["order-service :8083"]
            payment["payment-service :8084"]
            hr["hr-service :8086"]
            sync["hr-sync-service :8087"]
            wiremock["wiremock :8080<br/>SAP of the mock profile"]
        end

        subgraph cache["network: cache"]
            redis[("Redis 7")]
        end

        subgraph database["network: database"]
            postgres[("PostgreSQL 16<br/>auth_db, product_db, order_db,<br/>payment_db, notification_db, hr_db,<br/>hr_sync_db")]
        end
    end

    browser -- "HTTPS" --> caddy
    caddy -- "pages, assets" --> frontend
    caddy -- "/api/**" --> gateway
    gateway -- "/api/auth/**" --> auth
    gateway -- "/api/products/**, /api/categories/**" --> product
    gateway -- "/api/cart/**, /api/orders/**" --> order
    gateway -- "/api/payments/**" --> payment
    gateway -- "/api/hr/**" --> hr
    gateway -- "/api/sync/**" --> sync
    gateway -. "where is each service?" .-> eureka
    order -- "Feign: /internal/products, /internal/stock/**" --> product
    payment -- "Feign: /internal/orders/**" --> order
    sync -- "Feign: /internal/employees/**" --> hr
    sync -- "OData v2" --> wiremock
    sync --> redis
    auth --> postgres
    product --> postgres
    order --> postgres
    payment --> postgres
    hr --> postgres
    sync --> postgres
```

Every service also registers itself in Eureka and sends it its health; those arrows are left out to keep the
picture readable.

### Containers

| Container | Image | Networks | Published on the server | Role |
|---|---|---|---|---|
| caddy | `caddy:2.11-alpine` | edge | 80, 443 (TCP and UDP) | Only public entry point: HTTPS certificate, compression, `/api/**` to the gateway, the rest to the frontend |
| frontend | `ecommerce-frontend` | edge | - | Static React build served by unprivileged nginx; `index.html` for every route of the app |
| api-gateway | `ecommerce-api-gateway` | edge, backend | - | Routes `/api/**` to the services by their Eureka name, uniform `ErrorResponse`, timeouts |
| discovery-server | `ecommerce-discovery-server` | backend | `127.0.0.1:8761` (through an SSH tunnel) | Eureka registry |
| auth-service | `ecommerce-auth-service` | backend, database | - | Accounts, login, JWT signing |
| product-service | `ecommerce-product-service` | backend, database | - | Categories, products, stock |
| order-service | `ecommerce-order-service` | backend, database | - | Carts and orders |
| payment-service | `ecommerce-payment-service` | backend, database | - | Simulated card payments |
| hr-sync-service | `ecommerce-hr-sync-service` | backend, database, messaging, cache | - | Synchronization with SAP SuccessFactors ([sap-integration.md](sap-integration.md)) |
| redis | `redis:7-alpine` | cache | - | Names of the SAP departments and job codes for hr-sync-service, 1 h; 48 MB, nothing on disk |
| wiremock | `wiremock/wiremock:3.13.2` | backend | - | The SAP SuccessFactors of the `mock` profile, from `infra/wiremock` |
| postgres | `postgres:16-alpine` | database | - | One instance, one database and one role per service, created by `infra/postgres/init-databases.sql` |
| zipkin | `openzipkin/zipkin:3.6` | backend, monitoring | `127.0.0.1:9411` (through an SSH tunnel) | Receives the spans of the gateway and the services; keeps the last 100 000 in memory |
| prometheus | `prom/prometheus:v3.15.1` | backend, monitoring | `127.0.0.1:9090` (through an SSH tunnel) | Scrapes `/actuator/prometheus` every 15 s, services found through Eureka; 15 days of history |
| alertmanager | `prom/alertmanager:v0.28.1` | monitoring | `127.0.0.1:9093` (through an SSH tunnel) | Emails the alerts of Prometheus, when `ALERT_EMAIL_TO` and an SMTP server are set |
| grafana | `grafana/grafana:13.1` | monitoring | `127.0.0.1:3001` (through an SSH tunnel) | Dashboard over Prometheus, traces of Zipkin in Explore; provisioned from `infra/grafana`, no volume |

### Networks

The Docker networks split who can reach whom, independently of the published ports:

- **edge**: Caddy, the frontend and the gateway. From the public side, nothing behind the gateway can even be
  resolved: a bug in nginx or Caddy cannot reach a service, Eureka or PostgreSQL directly.
- **backend**: the gateway, Eureka and the services. Calls between services stay here.
- **database**: PostgreSQL and the services that own a database. The gateway and Eureka are not on
  it.
- **cache**: Redis and hr-sync-service, its only client.
- **monitoring**: Grafana, Prometheus, Alertmanager and Zipkin. Prometheus and Zipkin are also on backend, to scrape the
  applications and receive their spans; Grafana is only here, it reaches no service, Eureka or PostgreSQL.

On a laptop (`infra/docker-compose.yml` alone) each service also publishes its port on the host, to call it
directly or open its Swagger UI. The production override (`infra/docker-compose.prod.yml`) removes them all;
CI fails if any port other than Caddy's is published on every interface.

### Data ownership

| Database | Owner | Tables |
|---|---|---|
| `auth_db` | auth-service | `users` |
| `product_db` | product-service | `categories`, `products` |
| `order_db` | order-service | `carts`, `cart_items`, `orders`, `order_items` |
| `payment_db` | payment-service | `payments` |
| `hr_db` | hr-service | departments, positions, employees and everything HR ([database.md](database.md)) |
| `hr_sync_db` | hr-sync-service | `sync_log`, `sync_log_errors`, `processed_events` |

No service reads another one's tables and there is no foreign key between databases. A row keeps the
`productId`, `orderId` or user email it refers to, and the owner is asked over HTTP when the current value
matters (price, stock, order status).

Each owner also owns the **schema** of its database: its Flyway scripts (`src/main/resources/db/migration`) run
when it starts, before JPA, and are recorded in the `flyway_schema_history` table of that database. Hibernate
only validates the tables against the entities. A schema change is deployed with the service that needs it,
never as a separate step ([ADR 0005](adr/0005-flyway-migrations-instead-of-hibernate-ddl.md)).

## A request through the stack

Placing an order, then paying it, touches every layer. The JWT travels with each request from the browser;
the calls between services carry a short-lived `SERVICE` token instead.

```mermaid
sequenceDiagram
    autonumber
    actor U as Browser
    participant C as Caddy
    participant G as api-gateway
    participant O as order-service
    participant P as product-service
    participant Pay as payment-service

    U->>C: POST /api/orders (Bearer user JWT)
    C->>G: POST /api/orders
    G->>O: lb://order-service (found in Eureka)
    O->>O: check the JWT, read the cart of its email
    O->>P: POST /internal/stock/reservations (SERVICE token)
    P->>P: SELECT ... FOR UPDATE on the products, take the units
    P-->>O: 200 reserved lines (name, price) or 409 / 404
    O->>O: lock the cart, check it is still the same, save the PENDING order, empty the cart
    Note over O,P: if the save fails, POST /internal/stock/releases gives the units back
    O-->>U: 201 Location: /api/orders/{id}

    U->>C: POST /api/payments {orderId, cardNumber}
    C->>G: POST /api/payments
    G->>Pay: lb://payment-service
    Pay->>Pay: check the JWT, pg_advisory_xact_lock(orderId)
    Pay->>O: GET /internal/orders/{id} (SERVICE token)
    O-->>Pay: owner, status, total
    Pay->>Pay: simulate the card, save the payment
    Pay->>O: POST /internal/orders/{id}/paid
    O-->>Pay: order PAID
    Pay-->>U: 201 SUCCEEDED (or DECLINED, order stays PENDING)
```

What can go wrong on the way, and what the user gets:

| Failure | Where it is caught | Answer |
|---|---|---|
| Product short on stock | product-service, under the row lock | **409**, nothing reserved, cart untouched |
| Product edited by an ADMIN during an order | product-service, the same row lock | Both applied: an edit never changes the stock, and a stock adjustment is a difference (**409** if fewer units are left) |
| Two clicks on "order" | order-service, cart lock | One order; the second request finds the cart empty (**400**), its units go back |
| Cart changed in another tab while it is being ordered | order-service, cart lock | **409**, nothing ordered, cart kept, the units go back |
| product-service slow | order-service, no transaction during a call ([ADR 0009](adr/0009-short-transactions-and-retried-idempotent-writes.md)) | The requests that need it wait (**503** after 5 s), the others are answered: no database connection is held |
| Two clicks on "pay" | payment-service, advisory lock | One payment; the second finds the order `PAID` (**409**) |
| Order never paid | order-service, expiry job every minute | `CANCELLED` after 30 minutes, its units back in stock; while product-service is down it stays `PENDING` and is tried again |
| Cancellation and payment of the same order at once | order-service, row lock on the order | The first one wins, the second gets a **409** |
| product-service or order-service down, slow or failing | Feign client, retries then circuit breaker | **503** at once while the breaker is open ([ADR 0002](adr/0002-circuit-breaker-and-retries-around-feign-calls.md)) |
| product-service down while showing the cart | order-service fallback | **200** with the last known names and prices, `productsUpToDate: false` ([ADR 0003](adr/0003-fallback-for-the-cart-only.md)) |
| Service not registered in Eureka | gateway | **503** |
| Service answers after 15 s | gateway | **504** |
| Crash between the stock reservation and the order save, or `PAID` call lost after an accepted card | nowhere yet | Not compensated: the card is simulated. A saga or an outbox would cover it |
| Order cancelled or expired after payment-service checked it, before the card is charged | payment-service, `PAID` call refused (**409**) | The payment is not saved, but the card was charged: a real one would need a refund. An outbox would cover it |
| Release of the stock times out on a cancellation | nowhere yet | The order stays `PENDING`; if product-service did take the units back, they are given back again on the next try |

## Observability

Each request gets a **trace**: the gateway starts it (or continues the W3C `traceparent` of the client) and
passes it to the service, the Feign calls carry it to the next service. Every application sends its spans to
Zipkin, and writes the trace id in each log line. Prometheus **pulls** the metrics of every application, and
Grafana shows them next to the traces.

```mermaid
flowchart LR
    subgraph backend["network: backend"]
        gateway["api-gateway"]
        services["auth, product, order,<br/>payment services"]
        eureka["discovery-server<br/>Eureka"]
    end

    subgraph monitoring["network: monitoring"]
        zipkin["Zipkin :9411<br/>spans in memory"]
        prometheus["Prometheus :9090<br/>15 days of metrics"]
        grafana["Grafana :3001<br/>dashboard, Explore"]
    end

    gateway -- "spans" --> zipkin
    services -- "spans" --> zipkin
    prometheus -. "which instances?" .-> eureka
    prometheus -- "GET /actuator/prometheus<br/>(scraper account)" --> services
    grafana -- "PromQL" --> prometheus
    grafana -- "traces" --> zipkin
```

For an order, one trace holds the span of the gateway, the span of `POST /api/orders` in order-service, and
under it the Feign calls to product-service with their own server spans: Zipkin shows which one was slow or
failed. The health checks, the scrapes and the Eureka client calls are not traced, and not counted in the HTTP
metrics. The gateway is scraped like the services: its 429, 503 and 504 are counted nowhere else. Eureka exposes no metrics.
Why these tools: [ADR 0006](adr/0006-zipkin-prometheus-and-grafana-for-observability.md).

## Security

| Layer | How it is protected |
|---|---|
| Transport | Caddy terminates HTTPS with a Let's Encrypt certificate it renews itself; HTTP is redirected |
| Exposure | Only Caddy publishes a port on the server; Eureka, Zipkin, Prometheus, Alertmanager and Grafana listen on the loopback, reached through an SSH tunnel |
| Identity | auth-service hashes passwords with BCrypt and signs a JWT (RS256, `sub` = email, `role`, 1 h) with a private key no other service has |
| Brute force | The gateway lets each client IP address send 10 `login` / `register` requests in a row, then one every 6 s; past it, **429** without calling auth-service |
| Authorization | Each service checks the signature, expiry and role of the token itself with the public key, which cannot sign, without a database call: the gateway forwards the `Authorization` header and checks nothing |
| Roles | `USER` for every account created by `/register`; `ADMIN` only for the account created at start-up from `ADMIN_EMAIL` / `ADMIN_PASSWORD`; `EMPLOYEE`, `MANAGER` and `HR_ADMIN`, for the HR module, only set in the database; `SERVICE` only for tokens a service signs for its own calls |
| Internal endpoints | `/internal/**` is not routed by the gateway and only accepts a `SERVICE` token, signed with a key of its own (`SERVICE_TOKEN_SECRET`) that cannot make a user token |
| Ownership | The email of the token picks the cart, orders and payments: another user's order answers **404**, like a missing one |
| Databases | A service logs in with its own PostgreSQL role, neither superuser nor allowed to connect to another database, and only gets its own password: Compose passes each container the variables it names, not the whole `infra/.env` |
| Secrets | `JWT_PRIVATE_KEY`, `JWT_PUBLIC_KEY`, `SERVICE_TOKEN_SECRET`, `POSTGRES_PASSWORD`, the password of each service's role, `METRICS_PASSWORD` and `GRAFANA_ADMIN_PASSWORD` live in `infra/.env` on the server; the production Compose file refuses to start without them, and the services have no default token key (CI checks it). GitHub only holds the SSH key of the deploy user |
| Containers | Every image runs as a non-root user and has a `HEALTHCHECK`; CI fails an image that does not |
| Known vulnerabilities | CI fails an image with a critical vulnerability that has a fix (Trivy), CodeQL reads the code, Dependabot proposes the new versions ([CI](ci.md#security-scans)) |
| Actuator | `health` and `info` are public, `metrics` and `flyway` need an `ADMIN` token, `prometheus` only opens to the scraper account (HTTP Basic, in a filter chain of its own), every other endpoint is closed. The gateway only has `health`, `info` and `prometheus` (same account), and Caddy answers 404 to the last one from the internet. Eureka does not expose its metrics |

Two kinds of tokens, each with its own key ([ADR 0008](adr/0008-rs256-user-tokens-and-a-separate-service-key.md)):

| Token | Signed by, with | Checked by, with | Role |
|---|---|---|---|
| User | auth-service, `JWT_PRIVATE_KEY` (RS256) | every service, `JWT_PUBLIC_KEY` | `USER`, `ADMIN`, `EMPLOYEE`, `MANAGER` or `HR_ADMIN`, never `SERVICE` |
| Service, for `/internal/**` | order-service and payment-service, `SERVICE_TOKEN_SECRET` (HS256) | product-service and order-service, the same key | `SERVICE` only |

A leaked environment of product-service, order-service or payment-service gives no account: their public key
cannot sign a token, and their service key only opens `/internal/**`. The services have no default key and stop at
startup without theirs. Only the local Compose file sets dev-only keys, so that `docker compose up` works as is.

## From a commit to the server

```mermaid
flowchart LR
    pr["Pull request"]
    push["Push to main"]
    tag["Tag v1.2.0"]

    subgraph ci["CI workflow"]
        build["Build x6<br/>mvnw verify, Testcontainers ITs, JaCoCo"]
        fe["Build frontend<br/>Vitest, tsc, Vite"]
        compose["Validate Compose files,<br/>Caddyfile, deploy.sh"]
        docker["Docker images x7<br/>non-root + HEALTHCHECK checked"]
        build --> docker
        fe --> docker
    end

    pr --> ci
    push --> ci
    tag --> ci

    docker -- "main, tags only" --> ghcr[("ghcr.io<br/>latest, sha-#lt;commit#gt;, 1.2.0")]
    docker -- "pull request" --> stop(["built and checked, not pushed"])
    ghcr --> deploy["Deploy workflow<br/>after a green CI run on main"]
    deploy -- "SSH: copy infra/, run deploy.sh sha-#lt;commit#gt;" --> server["Server<br/>pull, wait until healthy,<br/>roll back if not"]
    server --> smoke["Call the public URL"]
```

- An image is only built from code whose tests passed, and only pushed from `main` or a release tag.
- The server always runs an exact commit (`sha-<commit>`), never `latest`. A roll back is a manual run of the
  *Deploy* workflow with an older tag.
- `deploy.sh` keeps the previous version and starts it again if a container of the new one never becomes
  healthy.

Details: [CI](ci.md) and the
[deployment guide](deployment.md).

## Architecture decisions

The choices that shaped this design, with the alternatives considered, are recorded as ADRs in
[adr/](adr/README.md): OpenFeign between services, the circuit breaker and retry rules, why only the cart has a
fallback, why the stack runs on a single server with Docker Compose, why Flyway owns the schema instead of
Hibernate, how the requests are traced and the metrics collected (Zipkin, Prometheus, Grafana), and why the
first application was retired once every route had moved to a service.
