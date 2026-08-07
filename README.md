# agri-saas-kotlin-backend

Multi-tenant agri-tech SaaS backend for the FarmerXential platform: farmer and farm records,
extension-worker workflows, ML-driven crop/farmer risk prediction, earth-observation and weather
data, and an admin dashboard with reporting, RBAC and tenant management.

Fully reactive — Spring WebFlux on Netty with Kotlin coroutines end to end, R2DBC against
PostgreSQL, Redis via Redisson, and stateless JWT auth.

![Kotlin](https://img.shields.io/badge/Kotlin-2.0.0-7F52FF)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.3.2-6DB33F)
![Java](https://img.shields.io/badge/JDK-21-orange)

---

## Architecture

```
                       ┌────────────────────────────┐
  browser / agri-ews ──▶│ Caddy (:80/:443, prod only)│
                       └──────────────┬─────────────┘
                                      │ http
                       ┌──────────────▼─────────────┐        ┌──────────────────┐
                       │  app — Spring WebFlux :8080│───────▶│ ml — FastAPI :8000│
                       │  base-path /api/v1         │        │ (AgroTech-ml-svc) │
                       └───┬────────────────────┬───┘        └──────────────────┘
                           │ R2DBC / JDBC       │ Redisson          ▲
                    ┌──────▼──────┐      ┌──────▼──────┐            │
                    │ PostgreSQL  │      │    Redis    │────────────┘
                    │ (Flyway)    │      │ cache/queue │  prediction job queue
                    └─────────────┘      └─────────────┘
```

Key properties:

- **Reactive throughout.** `suspend fun` in controllers/services, bridged to Reactor via
  `kotlinx-coroutines-reactor`. No blocking JDBC on the request path — Flyway is the only JDBC
  user, and it runs at startup only.
- **Multi-tenant.** Tenant identity comes from the JWT `tenantId` claim and is threaded through
  queries; see [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md#multi-tenancy).
- **Stateless JWT auth (HS256)**, validated by Spring Security's OAuth2 Resource Server support.
  The token is accepted from either the `Authorization` header or the `accessToken` cookie.
- **Authorization is per-endpoint**, expressed with `@PreAuthorize` over the reusable expressions in
  `core/security/Authz.kt`. Each combines a role gate (`RoleEnum`: `SUPER_ADMIN`, `ADMIN`, `FARMER`,
  `EXTENSION_WORKER`, `OFFICE_USER`, `GUEST`, `OWNER`) with `resource:action` permission checks
  resolved by `PermissionChecker` (supports `resource:*` and `*:*` wildcards).
- **Every outbound call is wrapped in resilience4j** — circuit breaker, retry with exponential
  backoff, semaphore bulkhead and time limiter, configured per instance (`fastapi-ml`, `weather-api`,
  `sentinel2-api`, `chirps-api`, `soilgrids-api`, `gdo-api`, `nasapower-api`) in `application.yml`.
- **ML is optional at runtime.** The prediction service degrades to `{"available": false}` when the
  FastAPI service is unreachable, so the rest of the API keeps serving.

## Tech stack

| Concern | Choice | Version |
|---|---|---|
| Language | Kotlin (JVM toolchain 21) | 2.0.0 |
| Framework | Spring Boot / WebFlux (Netty) | 3.3.2 |
| Concurrency | kotlinx-coroutines (core + reactor) | 1.8.1 |
| Database | PostgreSQL via R2DBC (`r2dbc-postgresql`) | — |
| Migrations | Flyway (`flyway-core`, `flyway-database-postgresql`, JDBC driver) | — |
| Cache / queue / rate limit | Redis via Redisson Spring Boot starter | 4.6.1 |
| Security | Spring Security + OAuth2 Resource Server, jjwt for minting | jjwt 0.12.6 |
| Resilience | resilience4j (spring-boot3 + kotlin) | 2.2.0 |
| Observability | Actuator, Micrometer + Prometheus registry, Micrometer Tracing (OTel bridge), OTLP exporter | — |
| API docs | springdoc-openapi (webflux-ui) | 2.6.0 |
| Image metadata | metadata-extractor (EXIF/GPS on farm photos) | 2.19.0 |
| Testing | JUnit 5, MockK, reactor-test, kotlinx-coroutines-test, spring-security-test | MockK 1.13.11 |
| Build | Gradle (Kotlin DSL) | 8.8 |

## Getting started

### Prerequisites

- JDK 21
- Docker + Docker Compose (for Postgres/Redis, or the whole stack)
- Gradle is **not** required as a separate install — see [Building](#building) below

### Configuration

Copy the template and fill it in. `.env` is gitignored; Spring Boot loads it automatically via
`spring.config.import: "optional:file:.env[.properties]"`.

```bash
cp .env.example .env
```

| Variable | Purpose | Default (dev) |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | `dev` \| `uat` \| `prod` | `dev` |
| `DB_HOST` / `DB_PORT` / `DB_NAME` / `DB_USER` / `DB_PASSWORD` | Postgres, used by both R2DBC and Flyway | `localhost:5432/agrotech`, `postgres`/`postgres` |
| `REDIS_HOST` / `REDIS_PORT` | Redis | `localhost:6379` |
| `JWT_SECRET` | HS256 signing key. **Required** outside `dev` — the app refuses to start on the shipped dev secret. Generate with `openssl rand -base64 48` | dev-only default |
| `JWT_EXPIRATION_MS` / `JWT_ISSUER` / `JWT_AUDIENCE` | Token lifetime and claims | 24h |
| `COOKIE_SECURE` | Marks auth cookies `Secure`. Must be `false` on plain-HTTP localhost | `false` in dev, `true` otherwise |
| `CORS_ALLOWED_ORIGINS` | Comma-separated frontend origins | `http://localhost:3000,http://localhost:3001` |
| `FASTAPI_ML_URL` | ML inference service | `http://localhost:8000` |
| `STORAGE_BASE_PATH` | Upload root (`staging/` then promoted to `permanent/`) | `./data/uploads` |
| `SOILGRIDS_URL`, `NASA_POWER_URL`, `OPEN_METEO_URL`, `CHIRPS_URL`, `GDO_URL` | External data APIs | see `.env.example` |
| `SENTINEL_TOKEN_URL`, `SENTINEL_PROCESS_URL`, `SENTINEL_CLIENT_ID`, `SENTINEL_CLIENT_SECRET` | Sentinel Hub credentials for tile/EO features | empty |

Rate limits, cache TTLs and upload constraints are also environment-overridable — see the `app.*`
block in `src/main/resources/application.yml`.

### Running locally

Whole stack (Postgres with PostGIS, Redis, and the app built from the Dockerfile):

```bash
docker compose up -d
```

Or just the dependencies, and run the app from source:

```bash
docker compose up -d postgres redis
java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain bootRun
```

The local compose file has no `ml` service; prediction endpoints report unavailable unless something
is listening on `FASTAPI_ML_URL`.

Verify:

```bash
curl http://localhost:8080/api/v1/actuator/health
```

Flyway runs on startup against `db/migration` (`V2`–`V24`). It is configured with
`baseline-on-migrate` at version `1` because the base `agrotech` schema is owned by the earlier
NestJS/Drizzle backend; the Kotlin migrations layer on top of it.

### Building

This repo ships `gradle/wrapper/` but **no `gradlew` script**. Invoke the wrapper jar directly, or
use a Gradle 8.8 installation:

```bash
java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain bootJar
java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain test
```

CI pins Gradle 8.8 via `gradle/actions/setup-gradle` and runs `gradle test` / `gradle bootJar`
directly; the Dockerfile builds inside `gradle:8.8-jdk21-alpine`.

## API surface

Everything is served under **`/api/v1`** (`spring.webflux.base-path`), port `8080`.

| Path | Notes |
|---|---|
| `/api/v1/auth/{login,register,refresh,logout}` | Public. IP-keyed rate limit: 10 req / 60s |
| `/api/v1/actuator/health`, `/api/v1/actuator/info` | Public. `info` carries `build.commit`, `build.version`, `build.time` |
| `/api/v1/actuator/**` (metrics, prometheus) | `ADMIN` / `SUPER_ADMIN` only; `env` is exposed in dev/uat but dropped in prod |
| `/api/v1/health`, `/api/v1/ml/health` | Public liveness of the app and the ML dependency |
| everything else | Authenticated. Default rate limit 100 req / 60s per user; map tiles 1200 / 60s |
| `/api/v1/notifications` | WebSocket. Authenticated via the `Sec-WebSocket-Protocol` header with subprotocols `["access_token", <jwt>]` — the token never goes in the URL |

Full endpoint list, request/response shapes and required permissions:
[docs/API_REFERENCE.md](docs/API_REFERENCE.md).

## Project layout

```
src/main/kotlin/com/farmerxential/agri/
├── core/          cross-cutting: security (JWT, Authz, PermissionChecker), config
│   │              (SecurityConfig, WebSocketConfig, WebClientConfig, argument resolvers),
│   │              filters (correlation id, rate limiting, audit, telemetry), aspects,
│   │              exceptions, enums, cache, events
├── infra/         adapters to the outside world: database, redis (Redisson), queue
│   │              (Redisson-backed ML task queue), ml (FastAPI client), gis (Sentinel tiles),
│   │              weather, storage (pluggable FileStoragePort), websocket
├── modules/       feature modules — alerts, audit, auth, crops, dashboard, gis, interventions,
│   │              machinelearning, regions, roles, specialties, systemhealth, tenant, users,
│   │              weather
└── shared/        constants
```

Each module follows the same layering: `controller/` (API interface + `impl/`), `dto/{request,response}`,
`domain/{model,port,usecase}`, `data/{entity,repository}`. `modules/users` additionally nests the
`farmers`, `farms`, `extensionagents` and `officeusers` sub-domains. See
[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md#layering-convention).

Other paths of note:

| Path | Contents |
|---|---|
| `src/main/resources/db/migration/` | Flyway migrations |
| `src/main/resources/application{,-dev,-uat,-prod}.yml` | Base config plus per-profile overrides |
| `docker-compose.yml` / `docker-compose.prod.yml` | Local dev stack / production stack |
| `Caddyfile` | Production reverse proxy; `{$DOMAIN}` defaults to `:80` (plain HTTP) until an A record exists |
| `scripts/deploy.sh` | Runs on the VM: pull, restart, health-check |
| `.github/workflows/` | `deploy.yml` (test/build/deploy/rollback), `qodana_code_quality.yml` |

## Testing

```bash
java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain test
```

27 test classes, 92 tests, all passing. JUnit 5 with MockK; `WebTestClientIntegrationTest` covers the
HTTP layer and `ReactiveConcurrencyBenchmarkTest` exercises concurrency behaviour. CI runs
`gradle test --no-daemon` on every push to `master` and `development` and on PRs into `master`.

## Deployment

Target: a single GCE VM (`docker compose` + Caddy) in `europe-west2`, images in Google Artifact
Registry. Secrets live only in `/opt/agri/.env` on the VM and never pass through CI — see
`.env.prod.example` for the template.

| Trigger | What runs |
|---|---|
| push to `development` | `gradle test` only |
| PR into `master` | `gradle test` + `docker build` |
| push to `master` | test → build → push to Artifact Registry → copy deploy files to VM → `deploy.sh` → health check → record a GitHub Deployment |
| `workflow_dispatch` with `image_tag` | Rollback: skips test/build, verifies the tag exists in Artifact Registry, redeploys it |

Auth to GCP is keyless via Workload Identity Federation (`gh-deployer@<project>.iam.gserviceaccount.com`).
Required repo **Variables** (Settings → Secrets and variables → Actions → Variables); the workflow
fails fast if any are missing:

| Variable | Example |
|---|---|
| `GCP_PROJECT_ID` | `farmerxential-backend` |
| `GCP_PROJECT_NUMBER` | numeric project number |
| `GCP_REGION` | `europe-west2` |
| `GCE_INSTANCE` | `lalishank` |
| `GCE_ZONE` | `europe-west2-a` |

Images are tagged with the commit SHA:
`<region>-docker.pkg.dev/<project>/agri/backend:<sha>`. The SHA is baked into
`build-info.properties` at image build time (`--build-arg GIT_SHA`) and served at
`/api/v1/actuator/info`, so you can always confirm which build is live.

`scripts/deploy.sh` installs `docker-compose.prod.yml` and `Caddyfile` into `/opt/agri`, authenticates
to the registry with the VM's metadata token, pulls, `up -d --remove-orphans`, prunes old images, then
polls `/api/v1/actuator/health` for up to 200s. A build that never reports `UP` fails the job.

Production stack (`docker-compose.prod.yml`):

| Service | Image | Exposure |
|---|---|---|
| `caddy` | `caddy:2-alpine` | `:80`, `:443` — the only public ports |
| `app` | Artifact Registry, `${APP_IMAGE}` | compose network only |
| `ml` | `${ML_IMAGE}` (repo `AgroTech-ml-service`) | compose network only, reached at `http://ml:8000` |
| `postgres` | `postgres:17-alpine` | bound to `127.0.0.1:5432` — reachable only over an SSH tunnel |
| `redis` | `redis:7-alpine` | compose network only |

Uploads live on a named volume (`uploads:/data/uploads`), not the container filesystem, so a redeploy
does not take them with the old container.

### Rollback

Re-run the `deploy` workflow via **Actions → deploy → Run workflow** with `image_tag` set to a
previously deployed commit SHA (the Deployments tab lists them). Or, on the VM:

```bash
sudo APP_IMAGE=<registry>/<project>/agri/backend:<sha> \
  docker compose -f /opt/agri/docker-compose.prod.yml up -d
```

## Observability

- **Health** — `/api/v1/actuator/health` (details always shown), plus `/api/v1/health` and
  `/api/v1/ml/health` from `SystemHealthController`.
- **Build identity** — `/api/v1/actuator/info` returns `build.commit`, `build.version`, `build.time`.
- **Metrics** — Micrometer with a Prometheus registry at `/api/v1/actuator/prometheus`, tagged
  `application=agri-saas-kotlin-backend` and `environment=<profile>`. Admin-only.
- **Tracing** — Micrometer Tracing over the OpenTelemetry bridge with an OTLP exporter.
  `CorrelationIdWebFilter` puts a `traceId` in the MDC and every log line carries it
  (`[TraceID: %X{traceId}]`, see `logback-spring.xml`). Reactor automatic context propagation is
  enabled explicitly in `AgriApplication.kt` so the MDC survives thread hops.
- **Audit** — `AuditLogWebFilter` plus the `audit` module persist an audit trail.
- **Logs** — on the VM:

  ```bash
  sudo docker compose -f /opt/agri/docker-compose.prod.yml logs -f app
  ```

  They are also shipped to Google Cloud Logging under `logName "docker_containers"`:

  ```bash
  gcloud logging read 'logName:"docker_containers"' --limit 50 --project <project-id>
  ```

Log levels: `INFO` root / `DEBUG` app in dev and uat, `WARN` root / `INFO` app in prod.

## Documentation

| Doc | Covers |
|---|---|
| [docs/README.md](docs/README.md) | Documentation index |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Layering convention, module map, multi-tenancy, ML prediction pipeline |
| [docs/API_REFERENCE.md](docs/API_REFERENCE.md) | Every REST endpoint: method, path, auth, request/response shape |
| [docs/SECURITY.md](docs/SECURITY.md) | JWT structure, RBAC, rate limiting, validation, security headers, WebSocket auth, resilience config |
| [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) | Environment variables, Spring profiles, running locally, migrations |
| [docs/FRONTEND.md](docs/FRONTEND.md) | The companion Next.js app (`agri-ews`): server-side proxy, per-tab session model |
| [docs/CHANGELOG.md](docs/CHANGELOG.md) | What was built and fixed, by theme |
| [docs/diagrams/](docs/diagrams/) | System overview, ERD, class diagrams, auth/registration/prediction flows |
