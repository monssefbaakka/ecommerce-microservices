# Observability

With `docker compose --profile app`, four more containers follow what the stack does: **Zipkin** for the
traces, **Prometheus** for the metrics history, **Alertmanager** for the alerts, **Grafana** for the dashboards. Why these:
[ADR 0006](adr/0006-zipkin-prometheus-and-grafana-for-observability.md).

## Traces (Zipkin)

Every request gets a trace id, from the gateway to the last service it reaches. The gateway starts the trace (or
continues the W3C `traceparent` header sent by the client) and passes it to the service; the Feign calls carry it
on (order-service to product-service, payment-service to order-service). Each application sends its spans to
Zipkin, and writes the trace id and the span id in every log line, after its name and thread:

```
2026-11-21T14:08:10.297Z DEBUG 1 --- [order-service] [nio-8083-exec-9] [6b01a5ca309b5b7f242914dc3578de05-b0709a2a8efc917e] c.m.o.product.ProductServiceApi : [ProductServiceApi#reserve] ---> POST http://product-service/internal/stock/reservations HTTP/1.1
```

To follow a request: copy the trace id of a log line into the search box of **http://localhost:9411**, or search
Zipkin by service, endpoint, duration or error. Placing an order shows the span of the gateway, `POST
/api/orders` in order-service and, under it, the calls to product-service with the time spent in each.

The health checks, the Prometheus scrapes, the calls of the Eureka client and the steps of the Spring Security
filter chain are not traced: they would make most of the traces.

| Variable | Default | |
|---|---|---|
| `ZIPKIN_ENABLED` | `false` (`true` in Compose) | Send the spans. Off when an application runs alone (`./mvnw spring-boot:run`): the trace id is still in the logs |
| `ZIPKIN_URL` | `http://localhost:9411/api/v2/spans` (`http://zipkin:9411/...` in Compose) | Where to send them |
| `TRACING_SAMPLING_PROBABILITY` | `1.0` | Share of the requests whose spans are sent, e.g. `0.1` under real traffic. Set in `infra/.env` for the whole stack |

Zipkin keeps the spans in memory (100 000 at most): they are lost when its container restarts. When Zipkin is
down, the applications keep answering: they log one warning and drop the spans until it is back.

## Metrics (Prometheus)

Every 15 s, Prometheus reads `/actuator/prometheus` on every instance of the services and of the gateway: all but
discovery-server ([infra/prometheus/prometheus.yml](../infra/prometheus/prometheus.yml)). It asks Eureka which instances exist,
like the gateway: a second instance of a service is scraped as soon as it registers. 15 days (1 GB at most) of
history are kept in the `prometheus_data` volume.

**http://localhost:9090/targets** lists what is scraped (every line should be `UP`), and the query page runs
PromQL, e.g. `sum by (application) (rate(http_server_requests_seconds_count[5m]))`.

The scrape endpoint is protected by a dedicated account with HTTP Basic, not by a JWT (Prometheus cannot log in
and renew a token). The applications and Prometheus read the same two variables:

| Variable | Default | |
|---|---|---|
| `METRICS_USERNAME` | `prometheus` | Scraper account |
| `METRICS_PASSWORD` | `metrics-dev-only` | Its password; required on the server, no default there |

```bash
curl -u prometheus:metrics-dev-only http://localhost:8083/actuator/prometheus | grep orders_placed
```

## Alerts (Prometheus and Alertmanager)

Prometheus evaluates the rules of [infra/prometheus/alerts.yml](../infra/prometheus/alerts.yml) and hands the alerts
to Alertmanager, which sends them by email: grouped by alert, again every 12 h while they last, and once when they
end. Locally the emails are in Mailpit (**http://localhost:8025**). **http://localhost:9090/alerts** shows every rule
and its state, **http://localhost:9093** the alerts sent, and silences one during a maintenance.

| Alert | When | Look at |
|---|---|---|
| `ServiceDown` (critical) | No instance of a service answers for 2 min | `docker compose ps`, then the logs of the service |
| `RabbitMQDown` (critical) | 2 min | Its logs. The events wait in the outboxes |
| `HighErrorRate` (critical) | Over 5% of 5xx for 5 min | The `ERROR` lines of the service, their trace id in Zipkin |
| `RouteUnavailable` (critical) | Over 5% of 503 and 504 on a route of the gateway for 2 min | The service of the route: its logs, and whether it is registered in Eureka. If it answers the 503 itself, the service it calls |
| `DeadLetters` (critical) | An event in a dead letter queue for 1 min | [Dead letter queues](dead-letter-queues.md) |
| `LoginsRateLimited` | Over 150 logins refused (429) in 5 min, for 5 min | The addresses in the logs of Caddy: an attack, or many customers behind one address (`AUTH_RATE_LIMIT_CAPACITY`) |
| `HighLatency` | p95 over 1 s for 10 min | *Slowest endpoints* in Grafana, then a trace in Zipkin |
| `CircuitBreakerOpen` | 1 min | The service it calls |
| `OutboxStuck` | Events not published for 10 min | RabbitMQ, then the `not published` lines of the service |
| `QueueNotConsumed` | Events wait and nobody reads the queue for 5 min | The service named by the queue |
| `DatabaseConnectionsExhausted` | Requests wait for a connection for 2 min | Slow queries: `pg_stat_activity` |
| `HeapAlmostFull` | Over 90% of the heap for 15 min | *Heap used* in Grafana: a leak, or a limit too low |

The error rates and the latency need 0.1 request per second at least: one failed request at night is not an alert.
`HighErrorRate` and `HighLatency` leave the gateway out: it passes on the errors of the services, which already alert.
A service added to the stack needs its line in `ServiceDown` and its name in `prometheus.yml`.

The emails go through the SMTP server of notification-service (`SMTP_*`, `EMAIL_FROM`), to `ALERT_EMAIL_TO`
(`ops@example.com` locally). On a server no alert is sent until both are set in `infra/.env`; the alerts still show
in the two pages above. Prometheus and Alertmanager run on the same server as the rest: **a server that is down sends
nothing**. Only a check from outside sees that.

The rules have tests, [alerts.test.yml](../infra/prometheus/alerts.test.yml), run by the CI:

```bash
docker run --rm --entrypoint promtool -v "$PWD/infra/prometheus:/config:ro" prom/prometheus:v3.15.1 \
  test rules /config/alerts.test.yml
```

## Dashboards (Grafana)

**http://localhost:3001**, `admin` / `admin` in dev (`GRAFANA_ADMIN_PASSWORD`). The home page is the
*E-commerce overview* dashboard, filtered by application:

| Row | Panels |
|---|---|
| Overview | Each scraped instance `UP` or `DOWN` |
| HTTP requests | Requests per second, share of 5xx, latency p95 per application, the 10 slowest endpoints, latency of the Feign calls between services |
| Resilience and business | Circuit breakers open or half open, orders, payments and cancellations per minute (and carts shown from the fallback), error log lines per minute |
| JVM and database | Heap used, CPU, database connections in use and waiting |
| Events | Events not published yet, messages waiting, dead letter queues |
| Gateway | Requests per route, and those it refused or got no answer for (429, 503, 504) |

The traces are in *Explore* → *Zipkin*: paste a trace id, or search by service. The data sources and the
dashboard are files in [infra/grafana](../infra/grafana), loaded at each start; Grafana has no volume, so a change
made in the UI is lost on restart: export the dashboard (*Share* → *Export*) into
`infra/grafana/dashboards/ecommerce-overview.json` to keep it.
