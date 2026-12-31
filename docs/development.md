# Development

How to run the stack on a laptop, run the tests, work on the frontend, and where the code lives. The API itself
is described in [api.md](api.md).

## Prerequisites

- Docker Desktop (running): enough to run the whole stack
- Java 21, to build or test a service outside Docker (no Maven needed: each service ships with the Maven wrapper)
- Node.js 22.12 or later, to work on the frontend

## Run the stack with Docker

```bash
docker compose -f infra/docker-compose.yml --profile app up -d --build --wait
```

| Container | URL | Role |
|---|---|---|
| `ecommerce-frontend` | `http://localhost:3000` | The web shop, in a browser |
| `ecommerce-api-gateway` | `http://localhost:8090` | Single entry point of the API: use this one |
| `ecommerce-auth-service` | `http://localhost:8081` | Register and login |
| `ecommerce-product-service` | `http://localhost:8082` | Categories and products |
| `ecommerce-order-service` | `http://localhost:8083` | Cart and orders |
| `ecommerce-payment-service` | `http://localhost:8084` | Payments |
| `ecommerce-hr-service` | `http://localhost:8086` | HR module (in progress) |
| `ecommerce-hr-sync-service` | `http://localhost:8087` | Sync with SAP SuccessFactors, see [sap-integration.md](sap-integration.md) |
| `ecommerce-wiremock` | `http://localhost:8089` | The SAP SuccessFactors of the `mock` profile (`/__admin/requests`: what hr-sync-service sent it) |
| `ecommerce-redis` | - | Cache of hr-sync-service, not published |
| `ecommerce-discovery-server` | `http://localhost:8761` | Eureka dashboard |
| `ecommerce-postgres` | `localhost:5432` | PostgreSQL |
| `ecommerce-grafana` | `http://localhost:3001` | Dashboards (`admin` / `admin` in dev), see [observability.md](observability.md) |
| `ecommerce-prometheus` | `http://localhost:9090` | Metrics history, queries and alert rules |
| `ecommerce-alertmanager` | `http://localhost:9093` | Sends the alerts by email, to Mailpit |
| `ecommerce-zipkin` | `http://localhost:9411` | Traces: one per request, across the services |

`--wait` returns once every container is `healthy`, i.e. answers on `/actuator/health/readiness` (`docker ps` shows the same status). The services wait for Eureka and PostgreSQL, the gateway starts last, once all of them are healthy: when the command returns, the first request through `:8090` gets an answer, not a 503 from a service still starting (about 1 min, plus the build the first time). Each one has its own database (`auth_db`, `product_db`, `order_db`, `payment_db`), owned by a PostgreSQL role of its own (`auth_service`...), both created by `infra/postgres/init-databases.sql` the first time the volume starts. With a volume created before the roles, the services stop on `password authentication failed for user "auth_service"`: start PostgreSQL alone and run the script once, the data is kept (`docker compose -f infra/docker-compose.yml up -d --wait postgres`, then `docker exec ecommerce-postgres psql -X -v ON_ERROR_STOP=1 -U ecommerce -d ecommerce -f /docker-entrypoint-initdb.d/init-databases.sql`). Or start again from empty databases: `docker compose -f infra/docker-compose.yml down -v` (it deletes the data). Without `--profile app`, Compose only starts PostgreSQL, for [a service run without Docker](#run-a-service-without-docker).

The containers do not share one network. Each joins only the ones it needs:

| Network | Containers | Why |
|---|---|---|
| `ecommerce-backend` | Eureka, the gateway and the four services, Prometheus and Zipkin | They find each other through Eureka and call each other (gateway routes, Feign clients); Prometheus reads their metrics, Zipkin receives their spans |
| `ecommerce-database` | PostgreSQL and the four services | Only the containers that own a database reach PostgreSQL |
| `ecommerce-edge` | the gateway and the frontend (and Caddy on the server) | The public side: the frontend reaches the gateway, nothing behind it |
| `ecommerce-cache` | Redis and hr-sync-service | Only its client reaches Redis |
| `ecommerce-monitoring` | Grafana, Prometheus, Alertmanager, Zipkin and Mailpit | Prometheus sends its alerts to Alertmanager, which emails them to Mailpit. Grafana queries Prometheus and Zipkin, and reaches no service, Eureka or PostgreSQL |

The gateway, the public entry point, and Eureka cannot even resolve the `postgres` host name: `docker exec ecommerce-api-gateway wget -qO- -T 2 http://postgres:5432` answers `bad address`. The published ports (`8090`, `5432`...) are not affected: the host still reaches every container.

To create an ADMIN account or set your own JWT key, copy `infra/.env.example` to `infra/.env` and fill it in (the file is ignored by git). Compose passes each service the variables it needs from it, and no other: `JWT_SECRET` goes to all of them, so they share the same key, the password of a database only to its service. A variable not named in the `environment` of the service in `docker-compose.yml` has no effect. Without `JWT_SECRET` there, Compose passes a dev-only key written in `docker-compose.yml`: the services themselves have no default and stop at startup without one.

The first start fills the catalog with 20 demo products and creates a test account, `demo@example.com` / `demo-password` (role `USER`). A catalog that already has a category or a product is left alone. `DEMO_DATA=false` in `infra/.env` turns both off; they are off by default on a server and outside Compose.

Each service has its own Dockerfile, built the same way (e.g. [services/order-service/Dockerfile](../services/order-service/Dockerfile)), in two stages: the JDK and Maven only exist in the build stage, the final image holds a JRE and the application, split into Spring Boot layers so that a code change only rebuilds the last one. It runs as a non-root user and sizes the heap from the container memory limit (`JAVA_TOOL_OPTIONS`).

In Compose, each Spring container is limited to 512 MB, so the JVM takes at most 384 MB of heap instead of 75% of all the memory given to Docker (a started service uses about 250 to 400 MB, `docker stats`). Its logs rotate at 10 MB, 3 files kept. These settings, the `app` profile and the restart policy are written once in the `x-spring-container` block of [infra/docker-compose.yml](../infra/docker-compose.yml) and merged into each service.

### Without building: the published images

The images built and tested by the CI are on GitHub Container Registry ([Published images](ci.md#published-images)). With the override [infra/docker-compose.ghcr.yml](../infra/docker-compose.ghcr.yml), Compose pulls them instead of building: no JDK and no Maven build on the machine, only Docker and this repository's `infra/` folder.

```bash
docker compose -f infra/docker-compose.yml -f infra/docker-compose.ghcr.yml --profile app up -d --wait
```

Only the image of each service changes: networks, health checks, memory limits and environment come from `docker-compose.yml`. The images are pulled again on every `up` (`latest` moves). `IMAGE_TAG` picks another version (`sha-<short sha>`, `1.2.0`, `1.2`), `IMAGE_REGISTRY` the images of a fork, both settable in `infra/.env`:

```bash
IMAGE_TAG=1.0.0 docker compose -f infra/docker-compose.yml -f infra/docker-compose.ghcr.yml --profile app up -d --wait
```

### Stop

```bash
docker compose -f infra/docker-compose.yml --profile app stop   # --profile app also stops the service containers
```

## Run a service without Docker

Start PostgreSQL alone (`docker compose -f infra/docker-compose.yml up -d`, the databases are created on the
first start), set the token keys in the shell (the services have no default), then start each one in its own
terminal, in this order:

```bash
# Once: a key pair and a service key. Then the same three exports in every terminal
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out jwt.pem   # outside the repository
export JWT_PRIVATE_KEY=$(openssl pkcs8 -topk8 -nocrypt -in jwt.pem -outform DER | base64 -w0)
export JWT_PUBLIC_KEY=$(openssl pkey -in jwt.pem -pubout -outform DER | base64 -w0)
export SERVICE_TOKEN_SECRET=$(openssl rand -base64 32)
cd services/discovery-server && ./mvnw spring-boot:run   # wait for "Started", dashboard on :8761
cd services/auth-service && ./mvnw spring-boot:run       # on Windows: mvnw spring-boot:run
cd services/product-service && ./mvnw spring-boot:run
cd services/order-service && ./mvnw spring-boot:run
cd services/payment-service && ./mvnw spring-boot:run
cd services/api-gateway && ./mvnw spring-boot:run        # then call http://localhost:8090/api/...
```

Each service serves its Swagger UI on its own port (`/swagger-ui.html` on `:8081` to `:8084`): every endpoint
with its request and response bodies, the paging parameters and every error code. To call a protected
endpoint: run `POST /api/auth/login`, copy the `token`, click **Authorize** and paste it. Ready-to-run requests
for VS Code (REST Client) or IntelliJ: [requests.http](requests.http).

## Tests

Each service is a separate Maven project with its own tests, run from its folder:

```bash
cd services/order-service    # or discovery-server, auth-service, product-service, payment-service, api-gateway
./mvnw test      # unit and slice tests (*Test): fast, no database, no Docker
./mvnw verify    # + integration tests (*IT) on a real PostgreSQL, + coverage report
```

| Kind | Classes | What they check |
|---|---|---|
| Unit | `*ServiceTest`, `*MapperTest`, `CartTest`, `OrderTest`, ... | Business rules with Mockito, no Spring context |
| Slice | `*ControllerTest`, `SecurityConfigTest` | HTTP layer with MockMvc: status codes, JSON, validation, security rules |
| Integration | `*IT` (`AuthFlowIT`, `CartFlowIT`, `OrderFlowIT`, `StockIT`, ...) | The whole service on PostgreSQL 16: real JWTs, transactions, concurrent orders, Flyway scripts |

The integration tests start a `postgres:16-alpine` container with [Testcontainers](https://testcontainers.com/):
Docker must be running, nothing else to set up. Without Docker they are skipped, not failed (CI fails if any was
skipped). Each test starts from empty tables. The coverage report is written to `target/site/jacoco/index.html`.
The tests sign their tokens with their own key, from `src/test/resources/config/application.yml`.

| Service | What the tests check |
|---|---|
| discovery-server | The registry starts, accepts registrations, serves the dashboard; only `health` and `info` are exposed (no `metrics`: no authentication) |
| auth-service | JWT, register / login rules, `ErrorResponse` bodies, security chain with MockMvc; `*IT` on PostgreSQL with Testcontainers (register then login, Actuator with `metrics` for ADMIN only, OpenAPI) |
| product-service | JWT check, category and product rules, paging and search, `ErrorResponse` bodies, security chain (401 / 403) with MockMvc; `*IT` on PostgreSQL with Testcontainers (catalog flow, Actuator with `metrics` for ADMIN only, OpenAPI) |
| product-service (stock) | Reservations all or nothing, release, `/internal/**` only for the `SERVICE` role; `StockIT` on PostgreSQL (rollback, last unit under concurrency) |
| order-service | JWT check, cart and order rules (stock, per-line maximum, stock given back if the order cannot be saved), product-service Feign client against a fake product-service in WireMock, found through the LoadBalancer (`SERVICE` token sent, 404 / 409 passed on, 503 when it fails, rejects the token, drops the connection, answers after the read timeout or is not registered), retries (reads, reservations and releases up to 3 times, a reservation under the same id, not after a timeout, the live instance reached when the other one is down), circuit breaker (opens after 5 failed calls, ignores 409, closes again, read from `application.yml`), fallback (last known products when product-service fails or its circuit breaker is open, forgotten once deleted, lines never seen kept without price, never for an order), cancellation (stock given back, **409** once paid or cancelled, nothing changes when product-service is down), expiry job (only orders older than the timeout, a paid one left alone, stops while product-service is down), business counters (`orders.placed` only once saved, `orders.cancelled` by reason, `cart.fallback` on each fallback), error decoder, `/internal/orders` for the `SERVICE` role only, mappers, `ErrorResponse` bodies; `*IT` on PostgreSQL with Testcontainers and an in-memory product-service (cart and order flows, cancellation and expiry of unpaid orders, cart shown while product-service is down, no database connection held while it is slow, concurrent orders, cart changed during its order, deleted products, Actuator with `metrics` for ADMIN only (circuit breaker, retries and business counters listed), OpenAPI) |
| payment-service | JWT check, simulated card, payment rules (`PAID` set in order-service on success, declined attempts kept, owner checked, 404 / 409 / 503), order-service Feign client against a fake order-service in WireMock (`SERVICE` token sent, 404 / 409 passed on, 503 when it fails, rejects the token, drops the connection, answers after the read timeout or is not registered), retries (reads up to 3 times, "mark paid" never twice, not after a timeout, the live instance reached when the other one is down), circuit breaker (opens after 5 failed calls, ignores 409, closes again, read from `application.yml`), `payments` counter by outcome (nothing counted when order-service refuses "mark paid"), error decoder, `ErrorResponse` bodies; `*IT` on PostgreSQL with Testcontainers and an in-memory order-service (payment flow, double payment stopped by the advisory lock, Actuator with `metrics` for ADMIN only, OpenAPI) |
| api-gateway | Routing to every service against stub services, 404 without route (no catch-all), 503 when a service is not registered or not answering, 504 when it answers after the response timeout, Actuator (no `metrics`: no JWT check in the gateway), `/actuator/prometheus` for the scraper account only, with the 429, 503 and 504 counted by route |

### Contract tests

The `*Contract*Test` classes check that the services still understand each other, on the files of
[contracts/](../contracts) that both sides read: the `/internal` calls and the events. No Docker needed. A change in
one of them, or a new call or event: [contracts/README.md](../contracts/README.md).

### End-to-end test

The tests above check one service at a time, its neighbours replaced by WireMock or an in-memory fake.
[e2e/shop_scenario.py](../e2e/shop_scenario.py) checks them together, on the stack started by Docker Compose: a
customer buys through the gateway, like the frontend does.

```bash
export ADMIN_EMAIL=admin@example.com ADMIN_PASSWORD=admin-pass   # or both in infra/.env, read by both commands
docker compose -f infra/docker-compose.yml --profile app up -d --build --wait
python3 e2e/shop_scenario.py    # on Windows: python e2e/shop_scenario.py
```

| Step | What it checks |
|---|---|
| Stack | auth-service, product-service, order-service and payment-service answer through the gateway (it waits while the gateway has not found them in Eureka yet); the frontend serves the shop and sends `/api` to the gateway |
| Catalog | The ADMIN creates a category and a product of 5 units at 199.99 |
| Customer | A new account registers and logs in: its token is accepted by every service, refused on the catalog (403) |
| Order | 2 units in the cart (399.98), the order is `PENDING`, the cart empty, product-service reserved the 2 units |
| Payment | A declined card leaves the order `PENDING`; an accepted one charges 399.98, the order becomes `PAID` (event `payment.succeeded`); paying again gives 409, paying another user's order 404 |
| Cancellation | A second order reserves 1 unit; cancelled, the unit is back in stock; the `PAID` order cannot be cancelled (409) |
| Events | notification-service sent the 4 emails of the 2 orders (read in Mailpit), and no event is in a dead letter queue |

It needs only Python 3.10 or later, no package. Each run creates its own customer, category and product: it can
be run again on the same stack, but it leaves them in the databases. Exit code 1 at the first failed check, with
the request and the answer. The CI runs it on every pull request ([End-to-end job](ci.md#end-to-end-job)).

`python3 e2e/dlq_replay.py`, on the same stack, checks the [dead letter queues](dead-letter-queues.md): the alert
email of an event nobody handled, and its replay. About two minutes.

## Frontend

A small web shop in [frontend/](../frontend/), on top of the gateway: React 19 and TypeScript, built by Vite, no UI library. It only calls `/api/**` on its own origin, so the gateway needs no CORS setting.

| Page | Path | Who |
|---|---|---|
| Catalog: search by name, filter by category, sort, pages (kept in the URL) | `/` | everyone |
| Product, add to cart (up to the stock left) | `/products/:id` | everyone, cart once logged in |
| Login, register (then logged in at once) | `/login`, `/register` | visitors |
| Cart: quantities, remove, empty, place the order | `/cart` | logged in |
| Order history, and one order with its payment form and a cancel button while `PENDING` | `/orders`, `/orders/:id` | logged in |
| Payment history, declined attempts included | `/payments` | logged in |
| Categories and products: create, edit, delete | `/admin` | `ADMIN` |

The JWT of auth-service is kept in `localStorage` and sent as `Authorization: Bearer` with each request. The app only reads its claims (email, role, expiry date) to show the right links; the services still check the signature and the role on every request. The user is logged out at the expiry date of the token, or as soon as a request sent with it gets a 401. The messages of the services (`ErrorResponse`) are shown as they come, under the right field for a 400. When product-service is down, the cart says that its prices are the last known ones and the order button waits for it to come back.

Payments are simulated by payment-service: a card number ending in `0002` is declined, any other one of 16 digits is accepted (`4242 4242 4242 4242`). The first `ADMIN` account comes from `ADMIN_EMAIL` and `ADMIN_PASSWORD` in `infra/.env`.

### Run it in development

The stack must be running (at least the gateway on `:8090`, see [Run the stack with Docker](#run-the-stack-with-docker)). Node.js 22.12 or later:

```bash
cd frontend
npm install
npm run dev        # http://localhost:5173, /api/** forwarded to http://localhost:8090
```

Pages reload on each save. `API_URL=https://shop.example.com npm run dev` points the dev server to another gateway.

| Command | What it does |
|---|---|
| `npm test` | Vitest unit tests (JWT reading, fetch client, query strings, formatting) |
| `npm run typecheck` | TypeScript check, strict mode |
| `npm run build` | Type check, then the static files in `dist/` |

### In a container

[frontend/Dockerfile](../frontend/Dockerfile) builds the app with Node.js, then keeps only the static files and nginx (official image, run as the `nginx` user: never root, port 8080). [frontend/nginx/default.conf.template](../frontend/nginx/default.conf.template) answers `index.html` for every route of the app (a reload on `/orders/12` works), lets the browser keep the hashed assets for a year, and forwards `/api/**` to `API_GATEWAY_URL` (`http://api-gateway:8090` by default), looking up the address of the gateway again every 10 s so that recreating the gateway does not break it. On the server, Caddy sends `/api/**` to the gateway itself and only the pages to this container.

## Project structure

```
.
├── services/        one Maven project per service, each with its Dockerfile
│   ├── discovery-server/   Eureka registry
│   ├── auth-service/       register, login, JWT signing
│   ├── product-service/    categories, products and stock, ADMIN writes checked from the JWT
│   ├── order-service/      cart and orders of the logged-in user, stock reserved in product-service
│   ├── payment-service/    simulated card payments, sets the order to PAID
│   └── api-gateway/        single entry point, routes /api/** to the services
│   each service: src/main/java/com/monssef/<service>/
│       ├── <feature>/      entity, repository, service, controller, mapper, dto/ (e.g. cart/, order/, product/)
│       ├── auth/           JWT filter, SERVICE tokens for the calls to another service
│       ├── common/         ErrorResponse, GlobalExceptionHandler, business metrics
│       └── config/         security, Feign, OpenAPI
│   and src/main/resources/db/migration/   Flyway scripts V1__*.sql, V2__*.sql... (one per schema change)
├── frontend/        React + TypeScript web shop (Vite), with its Dockerfile and nginx config
│   └── src/
│       ├── api/         fetch client (JWT, ErrorResponse → ApiError), one function per endpoint, JSON types
│       ├── auth/        session read from the JWT, kept in localStorage
│       ├── cart/        cart count shown in the header
│       ├── pages/       catalog, product, cart, orders, payments, login, register, admin
│       └── admin/       ADMIN forms for categories and products
├── infra/           Docker Compose file (PostgreSQL; app profile: the services, the frontend, the monitoring),
│                    .env.example, docker-compose.ghcr.yml (same stack from the images published on ghcr.io),
│                    docker-compose.prod.yml and deploy.sh (the server)
│   ├── caddy/       Caddyfile: HTTPS entry point of the server
│   ├── grafana/     data sources (provisioning/) and dashboards (dashboards/), loaded at each start
│   ├── postgres/    init-databases.sql: one database and one role per service
│   └── prometheus/  prometheus.yml: what Prometheus scrapes (services found through Eureka); alerts.yml and its tests
├── e2e/             shop_scenario.py: end-to-end test of the stack started by Docker Compose
├── docs/            architecture, decisions (adr/), API, services, database, CI, deployment, observability
└── .github/         CI and deploy workflows (workflows/), issue and pull request templates
```

The code is organized by feature rather than by layer. Controllers only ever receive and return DTOs, never
entities. Each feature has a MapStruct mapper (`ProductMapper`, `OrderMapper`, ...) that converts between the
two; the implementation is generated by Maven at compile time in `target/generated-sources/annotations`. The
build fails if a DTO field is not mapped (`unmappedTargetPolicy=ERROR`), so adding a field to a DTO cannot
silently return `null`.

The code of phases 1 to 4 was split into these services in phase 5. Once every route had moved, the first
application was removed ([ADR 0007](adr/0007-retire-the-first-application.md)); its last version is at commit
[`2c83b31`](https://github.com/monssefbaakka/ecommerce-microservices/tree/2c83b31e256edfcd1e8d2f7da283554ba0be0675).
