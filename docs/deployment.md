# Deployment

The whole stack runs on **one Linux server with Docker**, from the images that the CI publishes on GitHub
Container Registry: nothing is built on the server. Once the server is set up as below (without the `DEPLOY_HOST`
variable the deploy job is skipped), each merge to `main` is deployed automatically once its tests pass. Why one server and Docker Compose rather than a PaaS or Kubernetes: [ADR 0004](adr/0004-deploy-on-a-single-server-with-docker-compose.md).

```mermaid
flowchart LR
    dev([git push / merge]) --> ci["CI workflow<br/>tests, images"]
    ci -- "push image sha-1a2b3c4" --> ghcr[(ghcr.io)]
    ci -- "passed on main" --> deploy["Deploy workflow"]
    deploy -- "SSH: infra files,<br/>deploy.sh sha-1a2b3c4" --> server
    subgraph server["Server (Docker)"]
        caddy["Caddy :80 / :443<br/>HTTPS"] -- "/api/**" --> gateway["api-gateway"]
        caddy -- "pages" --> frontend["frontend<br/>nginx"]
        gateway --> services["auth, product, order,<br/>payment"]
        services --> postgres[(PostgreSQL)]
    end
    server -. "docker pull" .-> ghcr
    user([Client]) -- "https://DOMAIN" --> caddy
```

| File | Role |
|---|---|
| [infra/docker-compose.prod.yml](../infra/docker-compose.prod.yml) | Merged over `docker-compose.yml` and `docker-compose.ghcr.yml`: no port published but Caddy's, secrets required, Caddy in front of the gateway and the frontend |
| [infra/caddy/Caddyfile](../infra/caddy/Caddyfile) | HTTPS for `DOMAIN` (Let's Encrypt certificate, renewed by Caddy), `/api/**` sent to the gateway, the other paths to the frontend |
| [infra/deploy.sh](../infra/deploy.sh) | Run on the server: pulls one image version, waits until every container is healthy, rolls back if one is not |
| [.github/workflows/deploy.yml](../.github/workflows/deploy.yml) | After CI passed on `main`: copies `infra/` to the server over SSH and runs `deploy.sh` with the image of that commit |

## What you need

- A Linux server with a public IP address: **x86_64** (the images are built for `linux/amd64` only, an ARM
  server cannot run them), **4 GB of RAM** at least, 2 vCPUs, 20 GB of disk. Ubuntu 24.04 is used below; any
  distribution with Docker works. Most cloud providers sell such a machine for a few euros a month.
- SSH access to it.
- A domain name pointing to its IP address (an `A` record), or none: `<IP with dashes>.sslip.io` resolves
  to the IP written in it (`203-0-113-10.sslip.io` → `203.0.113.10`), and Let's Encrypt gives it a certificate.

Six JVMs are limited to 512 MB each in Compose, plus PostgreSQL, Caddy, the nginx of the frontend (64 MB), and
Zipkin, Prometheus and Grafana (about 530 MB together). Once started they use a little under 3 GB together
(`docker stats`): 4 GB leaves room for the system and the peaks, not much more. On a tight server, the three
observability containers are the first ones to stop (`dc stop zipkin prometheus grafana`): the shop does not
depend on them, the spans are dropped and the metrics no longer recorded until they start again.

## 1. Prepare the server (once)

As `root` on the server:

```bash
# Docker Engine and the Compose plugin (2.24.4 or later is needed by docker-compose.prod.yml)
curl -fsSL https://get.docker.com | sh

# A user for the deployments, allowed to use Docker
adduser --disabled-password --gecos "" deploy
usermod -aG docker deploy

# Firewall: SSH, HTTP and HTTPS (HTTP/3 over UDP)
ufw allow OpenSSH
ufw allow 80/tcp
ufw allow 443/tcp
ufw allow 443/udp
ufw --force enable
```

> Being in the `docker` group is the same as being `root` on that machine (a container can mount `/`). Keep
> the private key of `deploy` only in the GitHub secret below.

Docker writes its own firewall rules for the published ports, before those of `ufw`: a port published by a
container is open to the internet whatever `ufw` says. That is why `docker-compose.prod.yml` publishes no port
of the stack except Caddy's 80 and 443, and Eureka's dashboard on `127.0.0.1` only. The CI fails if another
port gets published on every interface.

## 2. Secrets, on the server only

As `deploy` (`su - deploy`), create `~/ecommerce/infra/.env`. It never leaves the server: the deploy workflow copies the
other files of `infra/` next to it and never touches it.

```bash
mkdir -p ~/ecommerce/infra
cd ~/ecommerce/infra
# RSA key pair of the user tokens: the private key for auth-service, the public key for the other services
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out jwt.pem
cat > .env <<EOF
JWT_PRIVATE_KEY=$(openssl pkcs8 -topk8 -nocrypt -in jwt.pem -outform DER | base64 -w0)
JWT_PUBLIC_KEY=$(openssl pkey -in jwt.pem -pubout -outform DER | base64 -w0)
SERVICE_TOKEN_SECRET=$(openssl rand -base64 32)
POSTGRES_PASSWORD=$(openssl rand -hex 24)
AUTH_DB_PASSWORD=$(openssl rand -hex 24)
PRODUCT_DB_PASSWORD=$(openssl rand -hex 24)
ORDER_DB_PASSWORD=$(openssl rand -hex 24)
PAYMENT_DB_PASSWORD=$(openssl rand -hex 24)
NOTIFICATION_DB_PASSWORD=$(openssl rand -hex 24)
HR_DB_PASSWORD=$(openssl rand -hex 24)
HR_SYNC_DB_PASSWORD=$(openssl rand -hex 24)
METRICS_PASSWORD=$(openssl rand -hex 24)
GRAFANA_ADMIN_PASSWORD=$(openssl rand -hex 12)
DOMAIN=shop.example.com
ADMIN_EMAIL=admin@example.com
ADMIN_PASSWORD=$(openssl rand -hex 12)
EOF
chmod 600 .env
shred -u jwt.pem   # its content is in .env now
cat .env   # note the ADMIN_PASSWORD and the GRAFANA_ADMIN_PASSWORD
```

| Variable | |
|---|---|
| `JWT_PRIVATE_KEY` | Required. RSA private key auth-service signs the user tokens with (RS256). No other container gets it |
| `JWT_PUBLIC_KEY` | Required. Its public half: product-service, order-service and payment-service check the tokens with it |
| `SERVICE_TOKEN_SECRET` | Required. Key of the `SERVICE` tokens the services send each other on `/internal/**` (HS256) |
| `AUTH_DB_PASSWORD`, `PRODUCT_DB_PASSWORD`, `ORDER_DB_PASSWORD`, `PAYMENT_DB_PASSWORD`, `NOTIFICATION_DB_PASSWORD`, `HR_DB_PASSWORD`, `HR_SYNC_DB_PASSWORD` | Required. Password of the PostgreSQL role of each service. To change one: the new value here, then deploy again (`deploy.sh` sets it in PostgreSQL) |
| `POSTGRES_PASSWORD` | Required. Password of the superuser, used by no service. Read by PostgreSQL when its volume is created, the first time only: to change it later, `ALTER USER ecommerce PASSWORD '...'` in `psql`, then the new value here |
| `METRICS_PASSWORD` | Required. Password of the account Prometheus reads `/actuator/prometheus` with, in every application and in Prometheus |
| `GRAFANA_ADMIN_PASSWORD` | Required. Password of the `admin` account of Grafana. Grafana keeps no state: a new value applies at the next restart of its container |
| `DOMAIN` | The domain served over HTTPS. Not set: plain HTTP on port 80 (to test with the IP address only) |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | Optional. An ADMIN account created at startup, to manage the catalog |
| `ALERT_EMAIL_TO` | Optional. Who gets the [alerts](observability.md#alerts-prometheus-and-alertmanager) by email. Needs the SMTP server of notification-service (`SMTP_HOST`...) |
| `DEMO_DATA` | Optional, `false` on a server. `true` fills an empty catalog and creates the test account `demo@example.com`, whose password is public: for a public demo only |

The other variables of [.env.example](../infra/.env.example) work the same as locally.

**A server set up with `JWT_SECRET`** (before [ADR 0008](adr/0008-rs256-user-tokens-and-a-separate-service-key.md)):
add the three keys to `.env` before the first deploy that needs them, with the same commands, then remove
`JWT_SECRET`. Without them, `deploy.sh` fails on `docker compose pull` ("JWT_PRIVATE_KEY must be set in
infra/.env") and the containers already running are left as they are. The tokens issued before are refused
afterwards: everyone logs in again once.

## 3. Deploy key and GitHub settings

On your machine, a key pair used only by the deploy workflow:

```bash
ssh-keygen -t ed25519 -N "" -C "github-actions-deploy" -f deploy_key

# Authorized for "deploy" (which has no password), through your root access
cat deploy_key.pub | ssh root@203.0.113.10 'install -d -m 700 -o deploy -g deploy ~deploy/.ssh &&
  cat >> ~deploy/.ssh/authorized_keys && chown deploy:deploy ~deploy/.ssh/authorized_keys && chmod 600 ~deploy/.ssh/authorized_keys'

# The host key of the server, which the workflow will accept and no other
ssh-keyscan -t ed25519 203.0.113.10 > known_hosts
ssh-keygen -lf known_hosts        # compare with "ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub" run on the server
```

Then in the repository, *Settings* → *Secrets and variables* → *Actions*, or with the GitHub CLI:

```bash
gh secret set DEPLOY_SSH_KEY < deploy_key
gh variable set DEPLOY_HOST --body 203.0.113.10
gh variable set DEPLOY_USER --body deploy
gh variable set DEPLOY_KNOWN_HOSTS < known_hosts
gh variable set DEPLOY_URL --body https://shop.example.com
rm deploy_key                     # it now only lives in the GitHub secret
```

| Name | Kind | |
|---|---|---|
| `DEPLOY_SSH_KEY` | secret | Private key of `deploy` |
| `DEPLOY_HOST` | variable | IP address or host name of the server. **Not set: the deploy workflow is skipped** |
| `DEPLOY_USER` | variable | `deploy` |
| `DEPLOY_KNOWN_HOSTS` | variable | Output of `ssh-keyscan`: the runner refuses any other machine answering on that address |
| `DEPLOY_URL` | variable | Public URL. Checked after each deploy, shown on the *production* environment |
| `DEPLOY_PORT` | variable | Optional, SSH port, `22` by default |
| `DEPLOY_DIR` | variable | Optional, folder of the stack in the home of `DEPLOY_USER`, `ecommerce` by default |

The host key is public, a variable is enough. The secret and variables are set at the repository level: the
workflow reads `DEPLOY_HOST` to decide whether to run at all, before any environment is loaded.

## 4. First deploy

*Actions* → *Deploy* → *Run workflow* on `main`, tag left empty: it deploys the image of the last commit of
`main`. Or merge a pull request.

The first start takes a few minutes: the server pulls seven images, PostgreSQL creates the databases, and Caddy
gets the certificate of `DOMAIN` (ports 80 and 443 must already reach the server for that). Then:

```bash
curl https://shop.example.com/api/products
```

and `https://shop.example.com` in a browser opens the web shop.

## Each merge to main

1. The [CI](../.github/workflows/ci.yml) tests every project and pushes its images, tagged
   `sha-<7 first characters of the commit>` (and `latest`).
2. Once that run passed, the [Deploy workflow](../.github/workflows/deploy.yml) starts. It runs on a push to
   `main` only: not on a pull request, not on a failed or cancelled CI run, not on a release tag. One deploy at a time.

| Step | What it does |
|---|---|
| Pick the version | `sha-<commit>` of the commit that CI just tested. Never `latest`: if `main` moved on in the meantime, the server still gets exactly what passed the tests |
| Checkout | `infra/` of that commit only |
| Set up SSH | The private key from the secret, the host key from `DEPLOY_KNOWN_HOSTS` |
| Copy the stack files | Every file of `infra/` in that commit, sent as a tar stream over SSH (no rsync or git on the server). `infra/.env` stays as it is. The CI checks that whatever a container mounts is one of those files |
| Deploy | `deploy.sh sha-<commit>` on the server, see below |
| Check the site | `GET $DEPLOY_URL/api/products?size=1` from the internet, through Caddy, the gateway, product-service and its database |
| Summary | Version, commit and URL in the job summary, and a deployment on the *production* environment |

[deploy.sh](../infra/deploy.sh) pulls every image of that version first: if one is missing, nothing is
stopped. It runs [init-databases.sql](../infra/postgres/init-databases.sql) again, which creates the missing
databases and roles and sets their passwords. Then `docker compose up --wait` recreates only the containers whose image changed and waits until each
one is healthy (5 min at most). If one never gets healthy, the version that ran before (kept in
`infra/.deployed-tag`) is started again and the deploy fails: the server is left with a working stack.
Finally, the images no container uses and older than a week are deleted.

Each application migrates its own database when it starts (Flyway, before JPA): a new `V<n>__*.sql` in a
service runs on the server when that service's container is recreated, and the container only gets healthy once
the migration succeeded. A failed migration therefore fails the deploy and the previous version is started again.
Flyway runs each script in a transaction on PostgreSQL, so a failed one leaves no half-applied change behind.

**The first deploy with Flyway** (#114, #115) finds databases that Hibernate created, with no
`flyway_schema_history` table. Each application records the existing tables as its baseline version instead of
failing, then creates the new indexes. No data is touched and nothing has to be done by hand. To check it
afterwards:

```bash
docker exec ecommerce-postgres psql -U ecommerce -d order_db \
  -c "SELECT version, description, type, success FROM flyway_schema_history ORDER BY installed_rank"
```

The first row is the `BASELINE` (`schema created by Hibernate before Flyway`), the next ones the scripts that ran.
On a server deployed for the first time, the databases are empty: every script runs from `V1` and there is no
baseline row.

**The first deploy with Zipkin, Prometheus and Grafana** (#118, #119) needs two new variables in
`infra/.env`, **before the merge**: `METRICS_PASSWORD` and `GRAFANA_ADMIN_PASSWORD` (see
[2. Secrets](#2-secrets-on-the-server-only)). Without them `docker compose` stops before pulling anything
(`required variable METRICS_PASSWORD is missing a value`): the deploy fails and the running version is not
touched. Add them, then run the Deploy workflow again by hand. The deploy then starts three more containers.

**The first deploy with one PostgreSQL role per service** needs four new variables in `infra/.env`, **before the
merge**: `AUTH_DB_PASSWORD`, `PRODUCT_DB_PASSWORD`, `ORDER_DB_PASSWORD` and `PAYMENT_DB_PASSWORD` (`openssl rand -hex 24`
for each). Without them `docker compose` stops before pulling anything. `deploy.sh` then creates the roles and gives
them the existing tables: no data is touched.

**The first deploy with hr-service** needs `HR_DB_PASSWORD` in `infra/.env`, **before the merge**
(`openssl rand -hex 24`). Without it `docker compose` stops before pulling anything. `deploy.sh` then creates the
`hr_service` role and the empty `hr_db`, which Flyway fills at the start of hr-service.

**The first deploy with hr-sync-service** needs `HR_SYNC_DB_PASSWORD` in `infra/.env`, **before the merge**
(`openssl rand -hex 24`), for the same reason: `deploy.sh` then creates the `hr_sync_service` role and the empty
`hr_sync_db`. It starts on the profile `mock` (the WireMock container stands for SAP SuccessFactors); a real tenant
needs `HR_SYNC_PROFILE=sap` and the `SAP_*` variables of [sap-integration.md](sap-integration.md).

While a container is recreated, its service is unavailable for a few seconds: the gateway answers **503**
for it, and Caddy holds the requests for up to 30 s while the gateway or the frontend itself restarts (no **502**).

To approve each deploy by hand, add required reviewers to the *production* environment
(*Settings* → *Environments*): the job then waits for a click.

## Roll back

*Actions* → *Deploy* → *Run workflow*, with an older tag: `sha-1a2b3c4` (any commit of `main` since the images
were published) or a release like `1.0.0`. Or directly on the server:

```bash
~/ecommerce/infra/deploy.sh sha-1a2b3c4
```

The Compose files used are those of the branch picked in *Run workflow* (or those already on the server), not
those of the old version: fine as long as they did not change in an incompatible way in between.

Rolling back never undoes a migration: the database keeps the schema of the newest version that ran. The older
image still starts, because Flyway ignores the scripts it does not know and Hibernate only validates the tables
and columns its entities use. That is why a migration must keep working with the previous version of the code:
a new column is nullable or has a default, and a column is dropped only in a later release, once no version that
could be rolled back to reads it ([ADR 0005](adr/0005-flyway-migrations-instead-of-hibernate-ddl.md)). Going back
to an image from before Flyway works too: Hibernate's `update` ignores `flyway_schema_history` and the new indexes.

## On the server

```bash
cd ~/ecommerce/infra
alias dc='docker compose -f docker-compose.yml -f docker-compose.ghcr.yml -f docker-compose.prod.yml --profile app'

dc ps                                     # state and health of every container
cat .deployed-tag                         # version running
docker logs -f ecommerce-order-service    # logs of one service (rotated at 10 MB, 3 files)
docker stats                              # memory and CPU of each container
docker exec -it ecommerce-postgres psql -U ecommerce -d order_db
```

The Eureka dashboard, Grafana, Prometheus, Alertmanager and Zipkin only listen on the server's loopback. One SSH tunnel
opens all five on your machine:

```bash
ssh -L 8761:localhost:8761 -L 3001:localhost:3001 -L 9090:localhost:9090 -L 9093:localhost:9093 -L 9411:localhost:9411 deploy@203.0.113.10
```

then `http://localhost:3001` (Grafana, `admin` / `GRAFANA_ADMIN_PASSWORD`), `http://localhost:9090/targets`
(Prometheus: every application should be `UP`), `http://localhost:9093` (Alertmanager), `http://localhost:9411` (Zipkin) and `http://localhost:8761`
(Eureka). The services' Actuator endpoints are not reachable from the internet (the gateway does not route
`/actuator/**`).

To find the trace of a failed request: the trace id is the first value between brackets after the service name
in its log lines (`docker logs ecommerce-order-service | grep ERROR`), to paste in the search box of Zipkin.

An event that could not be handled is in a dead letter queue: `./dlq.sh list`, then
[Dead letter queues](dead-letter-queues.md).

The containers restart by themselves after a crash or a reboot of the server (`restart: unless-stopped`).

### Backups

All the data is in the PostgreSQL volume. A daily dump of every database, kept 14 days (`crontab -e` as `deploy`):

```bash
0 3 * * * mkdir -p ~/backups && docker exec ecommerce-postgres pg_dumpall -U ecommerce | gzip > ~/backups/db-$(date +\%F).sql.gz && find ~/backups -name 'db-*.sql.gz' -mtime +14 -delete
```

Copy them off the server too (another machine, an object storage): a dump next to the database is lost with it.
To restore one on a fresh volume: `gunzip -c db-2026-11-13.sql.gz | docker exec -i ecommerce-postgres psql -U ecommerce -d postgres`
(the errors about the role and the databases that already exist can be ignored: the volume created them on its first start).

## Limits

- **One server:** if it goes down, the site is down. No load balancing between servers, and PostgreSQL runs
  next to the applications.
- **A few seconds of downtime per deploy** for each service whose image changed (one container per service).
- **No central logs:** `docker logs` on each container. The trace id in each line links them to the trace in
  Zipkin, and the metrics are in Prometheus and Grafana.
- **Traces kept in memory:** Zipkin loses them when its container restarts (each deploy that changes its image),
  and keeps the last 100 000 spans at most. Enough to look into a recent problem, not to audit the past.
- **amd64 only:** an ARM server would need images built for `linux/arm64` too.
