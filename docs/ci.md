# Continuous integration

Every pull request and every push to `main` runs the [CI workflow](../.github/workflows/ci.yml) on GitHub Actions. Nothing to set up: the runners already have Java and Docker.

The **CI** badge at the top of the README shows the last run on `main` (pushes only: a failing pull request does not turn it red) and links to its runs. The Java, Spring Boot and Spring Cloud badges read their version from the `pom.xml` of `main` (order-service's, and the gateway's for Spring Cloud), so they follow an upgrade without editing this file.

## Build job

One job per Maven project (the six services), run in parallel. The migrations and the frontend have a job of their own ([below](#migrations-job)). A failing project does not stop the others, so every broken project shows up in the same run.

| Step | What it does |
|---|---|
| No default JWT key | Fails if an `application.yml` gives `JWT_PRIVATE_KEY`, `JWT_PUBLIC_KEY` or `SERVICE_TOKEN_SECRET` a default: that key would be public on GitHub, and a deploy that forgets the variable would accept tokens anyone can sign |
| Build, test and package | `./mvnw -B verify`: compile, unit and slice tests, executable jar, integration tests on PostgreSQL with Testcontainers, coverage report. Each integration test starts the application on an empty database: the Flyway migrations run, then Hibernate validates the tables against the entities, so a broken migration or a forgotten one fails the build |
| No integration test skipped | Fails the job if any `*IT` was skipped. On a laptop without Docker they are skipped on purpose, but in CI a green run must mean they ran |
| Job summary | Number of unit and integration tests, line coverage and jar size, shown on the run page |
| Artifacts | The tested jar (`jar-<project>`) and the JaCoCo report (`coverage-<project>`), kept 7 days. When a job fails, the Surefire / Failsafe reports too (`test-reports-<project>`) |

The Maven dependencies are cached per project, keyed on its `pom.xml`: they are downloaded again only when that file changes. A new push on a pull request cancels the run still in progress for it.

## Migrations job

On a pull request only. Fails if the branch edits, renames or deletes a Flyway script that is already on `main` (`*/db/migration/V*.sql`): that script has run on the server, Flyway stored its checksum, and the next deploy would refuse to start. A schema change is always a new script ([Database schema](database.md)). The one exception is a script deleted along with its whole `db/migration` folder: the application that owned it was removed, and nobody migrates its database any more.

## Frontend job

`npm ci` (exactly the versions of `package-lock.json`), the Vitest unit tests, then `npm run build`: the strict TypeScript check of the whole app and the Vite build. The size of each built file goes into the job summary and the `dist/` folder is kept as the `frontend-dist` artifact (7 days). The npm cache is keyed on `package-lock.json`.

## Docker job

Once every build job and the frontend job have passed, the Docker image of each project is built from its own `Dockerfile`, as `ghcr.io/monssefbaakka/ecommerce-<project>`. An image is never built from code that fails its tests. The image is then checked: it must not run as root and must have a `HEALTHCHECK` (needed by Docker Compose to wait for it). Its user, health check and size go into the job summary.

It is also scanned ([below](#security-scans)).

On `main` and on a release tag, the checked image is then pushed to GitHub Container Registry (see [Published images](#published-images)). On a pull request it is only built and checked: the run never logs in to the registry.

The image layers are cached between runs, one cache per image: when only the code changed, the layer holding the Maven dependencies is reused. The push reuses the same cache, so nothing is compiled twice.

## Security scans

| Scan | Looks at | When | What it does |
|---|---|---|---|
| Trivy (Docker job) | The packages and libraries inside each image | Every run | A **critical** vulnerability that has a fix fails the job; the high ones are listed in the job summary |
| [CodeQL](../.github/workflows/codeql.yml) | The Java, TypeScript and Python code, and the workflows | Every pull request, `main`, every Monday | Results in the *Security* tab and on the lines of the pull request |
| [Dependabot](../.github/dependabot.yml) | The versions of Maven, npm, the actions and the Docker images | Every week | One pull request per ecosystem for the minor and patch versions |

A critical vulnerability published today fails a pull request that has nothing to do with it: upgrade the package (or
rebuild on the new base image) in a pull request of its own first. The Trivy image is pinned by digest: to upgrade it,
change the version and the digest together, once the release has been out for a while.

## End-to-end job

Once the Docker job has passed, the whole stack of `infra/docker-compose.yml` is started on one runner, like on a
laptop (`docker compose --profile app up --wait`), and [e2e/shop_scenario.py](../e2e/shop_scenario.py) buys
through the gateway: register, cart, order, card declined then accepted, cancellation, the emails in Mailpit, no
event in a dead letter queue ([End-to-end test](development.md#end-to-end-test)). It catches what the tests of a
single service cannot: a route of the gateway, a token one service signs and another refuses, a Feign call or an
event whose format changed on one side only.

The images are built with `docker buildx bake` from the Compose file, with the layer cache the Docker job has just
filled for the same commit: nothing is compiled again. The ADMIN account comes from the job's environment, and the
rate limit of `/api/auth/**` is raised so that the scenario's logins never get a 429. When it fails, the job shows
`docker compose ps` and the last lines of every log, and keeps all of them as the `e2e-logs` artifact (7 days).

On `main` the images are pushed by the Docker job, before this one ends; the [deploy](deployment.md) waits for the
whole run, so a failing end-to-end test stops it.

Then [e2e/dlq_replay.py](../e2e/dlq_replay.py) puts an event in a dead letter queue, waits for the email of the
alert, and replays the event with `infra/dlq.sh` ([Dead letter queues](dead-letter-queues.md)).

## Compose job

A separate job validates `infra/docker-compose.yml` with every service of the `app` profile (`docker compose config`), so that a broken Compose file fails the pull request rather than the next `docker compose up`. It does the same with `infra/docker-compose.ghcr.yml` merged over it, and fails if any service image is still a local build instead of a `ghcr.io` one. Then with the production override on top ([Deployment](deployment.md)): the job fails if any port other than Caddy's is published on every interface (Grafana, Prometheus, Alertmanager and Zipkin included), and it also validates the Caddyfile and runs ShellCheck on the scripts of `infra/`. The Prometheus configuration is checked by `promtool` from the Prometheus image of the Compose file, which also runs the tests of the alert rules; `amtool` checks the configuration Alertmanager starts with. And every Grafana dashboard must be valid JSON whose panels only query a data source of `datasources.yml`.

## Published images

The seven images are on GitHub Container Registry, under the [packages of the repository](https://github.com/monssefbaakka?tab=packages&repo_name=ecommerce-microservices): `ghcr.io/monssefbaakka/ecommerce-<project>`, with `<project>` one of `discovery-server`, `auth-service`, `product-service`, `order-service`, `payment-service`, `api-gateway`, `frontend`.

| Tag | Published by | Points to |
|---|---|---|
| `latest` | each push to `main` | The last image of `main` that passed the tests. Moves with every merge |
| `sha-<short sha>` | each push to `main`, each release tag | The image of that exact commit. Never moves |
| `1.2.0`, `1.2` | the git tag `v1.2.0` | A release. `1.2` moves to the last patch of 1.2 |

A release is a git tag pushed to GitHub, the workflow does the rest:

```bash
git tag v1.0.0
git push origin v1.0.0
```

The run token (`GITHUB_TOKEN`) pushes the images: no personal token or secret to create, and only the Docker job may write packages. Each image carries the OCI labels linking it to this repository and commit, an SBOM (every package and library inside it) and its build provenance (`docker buildx imagetools inspect ghcr.io/monssefbaakka/ecommerce-order-service:latest`). The tags and the digest published by a run are listed in its job summary.

A package created by its first push is **private**, even for a public repository. To let anyone pull without logging in, open each package once, then *Package settings* → *Change visibility* → *Public*. While a package is private, pulling it needs `docker login ghcr.io` with a personal access token that has the `read:packages` scope.
