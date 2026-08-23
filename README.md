# agri-saas-kotlin-backend

Multi-tenant agri-tech SaaS backend for the FarmerXential platform: farmer and farm records,
extension-worker workflows, ML-driven crop/farmer risk prediction, earth-observation and weather
data, and an admin dashboard with reporting, RBAC and tenant management.

Fully reactive — Spring WebFlux on Netty with Kotlin coroutines end to end, R2DBC against
PostgreSQL, Redis via Redisson, and stateless JWT auth. Tenant isolation is enforced in the
database itself, by Postgres row-level security.

Three Gradle modules: `contracts` → `platform` → `app`.

![Kotlin](https://img.shields.io/badge/Kotlin-2.0.0-7F52FF)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.3.2-6DB33F)
![Java](https://img.shields.io/badge/JDK-21-orange)
![Version](https://img.shields.io/badge/version-1.2.0-blue)

---

## Architecture

Production runtime topology — one VM, one compose network, one public entry point:

```mermaid
flowchart LR
    browser["browser / agri-ews"]
    pgadmin["pgAdmin on a laptop"]

    subgraph vm["GCE VM — docker compose network"]
        nginx["nginx:1.27-alpine<br/>published :80 and :443<br/>the only public ports"]
        app["app ×2 — Spring WebFlux on Netty :8080<br/>base-path /api/v1<br/>no published ports"]
        ml["ml — FastAPI :8000<br/>AgroTech-ml-service<br/>no published ports"]
        pg[("postgres:17-alpine<br/>published on 127.0.0.1:5432 only")]
        redis[("redis:7-alpine<br/>no published ports")]
    end

    subgraph vols["named volumes"]
        v1["postgres_data"]
        v2["redis_data"]
        v3["uploads, mounted at /data/uploads"]
        v4["letsencrypt and certbot_www"]
    end

    browser -->|"HTTPS"| nginx
    nginx -->|"proxy_pass app:8080"| app
    app -->|"R2DBC on the request path, Flyway JDBC at startup"| pg
    app -->|"Redisson: cache, rate limits, sessions, ML job queue"| redis
    app -->|"FASTAPI_ML_URL = http://ml:8000"| ml
    ml -->|"DATABASE_URL"| pg
    pgadmin -.->|"SSH tunnel to 127.0.0.1:5432"| pg

    pg -.- v1
    redis -.- v2
    app -.- v3
    nginx -.- v4
```

Postgres is the only backing service with a published port, and it is bound to the VM's loopback
rather than `0.0.0.0` — Docker writes its own iptables rules ahead of the VPC firewall, so a
`5432:5432` mapping would be internet-reachable regardless of GCP firewall rules. Loopback-bound,
the only way in is an SSH tunnel, which already requires an authenticated OS Login principal.

Locally (`docker-compose.yml`) there is no nginx and no `ml` service, Postgres runs the PostGIS
image, and the app publishes `8080` directly.

Key properties:

- **Reactive throughout.** `suspend fun` in controllers/services, bridged to Reactor via
  `kotlinx-coroutines-reactor`. No blocking JDBC on the request path — Flyway is the only JDBC
  user, and it runs at startup only.
- **Multi-tenant, enforced by the database.** Tenant identity comes from the JWT `tenantId` claim.
  `TenantScopedConnectionFactory` stamps every borrowed R2DBC connection with `app.tenant_id`, and
  Postgres row-level security policies (migrations `V32`–`V37`, `V40`–`V41`) read that setting — so a
  query that forgets its `WHERE tenant_id = ?` returns nothing rather than another tenant's rows.
  The app connects as the non-superuser role `agri_app` for exactly this reason; Flyway keeps
  connecting as the schema owner. See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md#multi-tenancy).
- **Stateless JWT auth (HS256)**, validated by Spring Security's OAuth2 Resource Server support.
  The token is accepted from either the `Authorization` header or the `accessToken` cookie.
- **Authorization is per-endpoint**, expressed with `@PreAuthorize` over the reusable expressions in
  `core/security/Authz.kt`. Each combines a role gate (`RoleEnum`: `SUPER_ADMIN`, `ADMIN`, `FARMER`,
  `EXTENSION_WORKER`, `OFFICE_USER`, `GUEST`, `OWNER`) with `resource:action` permission checks
  resolved by `PermissionChecker` (supports `resource:*` and `*:*` wildcards).
- **Every outbound call is wrapped in resilience4j** — circuit breaker, retry with exponential
  backoff, semaphore bulkhead and time limiter. Only a `default` config block is declared;
  instances (`fastapi-ml`, `weather-api`, `sentinel2-api`, `chirps-api`, `soilgrids-api`, `gdo-api`,
  `nasapower-api`, `geo-api`) are created on demand from it, with per-instance overrides only where
  a default is wrong (ML inference gets 30s instead of 5s).
- **ML is optional at runtime.** The prediction service degrades to `{"available": false}` when the
  FastAPI service is unreachable, so the rest of the API keeps serving.
- **Notifications go through a transactional outbox.** Email/SMS are written as outbox rows in the
  same transaction as the change that caused them, then swept and delivered by a background job
  (`infra/notifications/outbox`). Both channels default to a `log` provider, so nothing can leave a
  dev machine unless a real provider and key are configured.

### Build modules

The compiler, not a convention, holds the layering: `platform` cannot see `app`, so a piece of
foundation code can never reach into a feature.

```mermaid
flowchart LR
    contracts["<b>:contracts</b><br/>no project dependencies at all<br/>identity, tenant, notification,<br/>prediction, observability, weather"]
    platform["<b>:platform</b><br/>core/ + infra/ + shared/<br/>security, filters, persistence config,<br/>cache, outbound clients, websocket"]
    app["<b>:app</b><br/>modules/ — the 18 features<br/>the only module with a bootJar"]

    app --> platform
    app --> contracts
    platform --> contracts
```

Anything in `platform` that needs a feature's data reads it through a contract interface the
feature implements — `NotificationDispatcher` takes `UserDirectory` and `TenantDirectory`, the
WebSocket handler takes `UserPresence`. `contracts` depends on nothing, not even `platform`, which
is what stops a feature type from being routed through the foundation.

`ArchitectureRulesTest` asserts the rest as an exact-match ledger against a baseline: no foundation
→ feature references, no cycles in the feature graph, no `domain` importing `data`, no module
touching another module's `data`, one spelling per layer, one type per file, and no endpoints or
tables declared in `platform`. Adding a violation fails; fixing one without deleting its baseline
entry also fails, so the list can only shrink.

### How a request flows

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant Nginx
    participant Sec as Spring Security chain
    participant RL as RateLimitingWebFilter
    participant Ctl as Controller
    participant Svc as Service
    participant DB as Postgres / Redis
    participant Aud as AuditLogWebFilter

    C->>Nginx: GET /api/v1/admin-dashboard/users
    Nginx->>Sec: proxy_pass app:8080, sets X-Forwarded-Proto
    Sec->>Sec: CookieOrHeaderBearerTokenResolver reads the JWT from the Authorization header or the accessToken cookie
    Sec->>Sec: NimbusReactiveJwtDecoder verifies HS256, exp, nbf, iss, aud
    Note over Sec: 401 here if the token is absent or invalid.<br/>Public auth routes are skipped entirely, so a stale header cannot 401 a login.
    Sec->>RL: authenticated exchange
    RL->>DB: Redisson RRateLimiter tryAcquire on rate-limit:req:userId
    alt budget exhausted
        RL-->>C: 429 with Retry-After
    else allowed
        RL->>Ctl: the rest of the request is subscribed inside the Redis flatMap
        Ctl->>Ctl: PreAuthorize expression from Authz, evaluated by PermissionChecker
        Ctl->>Svc: suspend call, tenantId taken from CurrentUser
        Svc->>DB: port to adapter to R2DBC, or ReactiveRedisCache
        Note over DB: every borrowed connection is stamped with app.tenant_id,<br/>so row-level security answers the query, not just the WHERE clause
        DB-->>Svc: rows
        Svc-->>Ctl: domain models
        Ctl-->>C: ApiResponse JSON
    end
    Ctl-)Aud: doOnTerminate, POST PUT PATCH DELETE only
    Aud-)DB: audit row, subscribed independently so it never adds latency
```

The security chain registers at negative precedence, so `ReactiveSecurityContextHolder` is already
populated by the time the app's own `WebFilter` beans run — that is what lets the rate limiter key
its non-auth buckets on the authenticated user id. The app's filters
(`CorrelationIdWebFilter`, `TelemetryFilter`, `RequestResponseLoggingWebFilter`,
`RateLimitingWebFilter`, `AuditLogWebFilter`) declare no explicit `@Order`; they all sit at default
precedence and none of them depends on running before another.

Authorization detail (JWT claims, roles, permission wildcards) lives in
[docs/SECURITY.md](docs/SECURITY.md); tenant scoping in
[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md#multi-tenancy).

### Realtime notifications and presence

```mermaid
sequenceDiagram
    autonumber
    participant C as Browser
    participant Sec as Spring Security
    participant WS as AppNotificationWebSocketHandler
    participant R as Redis
    participant P as Prediction event listener

    C->>Sec: GET /api/v1/ws/notifications, Upgrade websocket<br/>Sec-WebSocket-Protocol: access_token, JWT
    Sec->>Sec: token pulled out of the subprotocol list, never the URL
    alt no valid JWT, or no tenantId claim
        WS-->>C: session closed, no frames ever delivered
    else authenticated
        Sec->>WS: 101 Switching Protocols, echoes back only the access_token marker
        WS->>WS: capture tenantId, roles and userId once, at connect
        WS->>R: markOnline on key online:tenantId:userId, TTL 90s
        loop every 30s while the socket is open
            WS->>R: heartbeat re-applies the 90s TTL
        end
        P->>WS: broadcastStatus with a NotificationPayload
        WS->>WS: shared sink filtered to this tenant and to the payload audienceRoles
        WS-->>C: JSON text frame with the job status
        C->>WS: disconnect
        WS->>R: markOffline
    end
```

The short TTL plus the 30s heartbeat is what makes an abandoned connection (closed lid, dropped
wifi) age out in about 90s instead of showing a user online indefinitely. Redisson calls are
blocking, so they run on `boundedElastic`, never the Netty event loop.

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
| `DB_HOST` / `DB_PORT` / `DB_NAME` / `DB_USER` / `DB_PASSWORD` | Postgres. `DB_USER` owns the schema and runs Flyway | `localhost:5432/agrotech`, `postgres`/`postgres` |
| `DB_APP_USER` / `DB_APP_PASSWORD` | The non-superuser role the app itself connects as, so row-level security applies. Created by `V31`, granted LOGIN by `V35`; set its password per environment with `ALTER ROLE agri_app PASSWORD '…'` — never in a migration | `agri_app` / empty |
| `REDIS_HOST` / `REDIS_PORT` | Redis | `localhost:6379` |
| `JWT_SECRET` | HS256 signing key. **Required** outside `dev` — the app refuses to start on the shipped dev secret. Generate with `openssl rand -base64 48` | dev-only default |
| `JWT_EXPIRATION_MS` / `JWT_ISSUER` / `JWT_AUDIENCE` | Token lifetime and claims | 24h |
| `COOKIE_SECURE` | Marks auth cookies `Secure`. Must be `false` on plain-HTTP localhost | `false` in dev, `true` otherwise |
| `CORS_ALLOWED_ORIGINS` | Comma-separated frontend origins | `http://localhost:3000,http://localhost:3001` |
| `FASTAPI_ML_URL` | ML inference service | `http://localhost:8000` |
| `STORAGE_BASE_PATH` | Upload root (`staging/` then promoted to `permanent/`) | `./data/uploads` |
| `SOILGRIDS_URL`, `NASA_POWER_URL`, `OPEN_METEO_URL`, `CHIRPS_URL`, `GDO_URL` | External data APIs | see `.env.example` |
| `SENTINEL_TOKEN_URL`, `SENTINEL_PROCESS_URL`, `SENTINEL_CLIENT_ID`, `SENTINEL_CLIENT_SECRET` | Sentinel Hub credentials for tile/EO features | empty |
| `FRONTEND_BASE_URL` | Where activation and password-reset links point | `http://localhost:3000` |
| `NOTIFICATIONS_ENABLED` | Master switch for outbox delivery | `false` |
| `NOTIFICATIONS_EMAIL_PROVIDER` / `RESEND_API_KEY`, or `SMTP_HOST` / `SMTP_PORT` / `SMTP_USERNAME` / `SMTP_PASSWORD` | Email channel: `log` (default), `resend`, or SMTP | `log` |
| `NOTIFICATIONS_SMS_PROVIDER` / `TERMII_API_KEY` / `TERMII_SENDER_ID` | SMS channel: `log` (default) or `termii` | `log` |
| `GEO_API_URL` / `GEO_API_ENABLED` | IP→location lookup for audit records; fails soft to "unknown" | `http://ip-api.com/json`, `true` |

Rate limits, cache TTLs, upload constraints, retention crons and outbound HTTP timeouts are also
environment-overridable — see the `app.*` and `notifications.*` blocks in
`app/src/main/resources/application.yml`.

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

Flyway runs on startup against `app/src/main/resources/db/migration` (`V2`–`V46`). It is configured with
`baseline-on-migrate` at version `1` because the base `agrotech` schema is owned by the earlier
NestJS/Drizzle backend; the Kotlin migrations layer on top of it.

### Building

This repo ships `gradle/wrapper/` but **no `gradlew` script**. Invoke the wrapper jar directly, or
use a Gradle 8.14.5 installation:

```bash
java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain bootJar
java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain test
```

`bootJar` and `bootRun` exist on `:app` only — it is the one module the Spring Boot plugin is
applied to, so the root-level task resolves there. `test` runs all three modules.

CI pins Gradle 8.14.5 via `gradle/actions/setup-gradle` and runs `gradle test` / `gradle bootJar`
directly; the Dockerfile builds inside `gradle:8.14.5-jdk21-alpine`.

## API surface

Everything is served under **`/api/v1`** (`spring.webflux.base-path`), port `8080`.

| Path | Notes |
|---|---|
| `/api/v1/auth/{login,register,refresh,logout}` | Public. `login`/`register`/`refresh` carry a tight IP-keyed rate limit of 10 req / 60s; `logout` uses the default bucket |
| `/api/v1/actuator/health`, `/api/v1/actuator/info` | Public. `info` carries `build.commit`, `build.version`, `build.time` |
| `/api/v1/actuator/**` (metrics, prometheus) | `ADMIN` / `SUPER_ADMIN` only; `env` is exposed in dev/uat but dropped in prod |
| `/api/v1/health`, `/api/v1/ml/health` | Public liveness of the app and the ML dependency |
| everything else | Authenticated. Default rate limit 100 req / 60s per user; map tiles 1200 / 60s |
| `/api/v1/ws/notifications` | WebSocket (also served at `/api/v1/`, for clients that open at the root). Authenticated via the `Sec-WebSocket-Protocol` header with subprotocols `["access_token", <jwt>]` — the token never goes in the URL. Deliberately **not** `/notifications`: that path is the REST inbox, and the socket mapping runs at order -1, so it would have swallowed it |

Controller base paths: `/auth`, `/admin-dashboard` (plus `/crops`, `/field`, `/regions`,
`/specialties` beneath it), `/agents`, `/alerts`, `/audit-logs`, `/farmers`, `/files`,
`/gis/sentinel`, `/health`, `/interventions`, `/ml`, `/notifications`, `/tenants`, `/weather`.

Full endpoint list, request/response shapes and required permissions:
[docs/API_REFERENCE.md](docs/API_REFERENCE.md).

## Project layout

```
contracts/src/main/kotlin/com/farmerxential/agri/contracts/
├── identity/      UserBrief, UserDirectory, UserPresence
├── tenant/        TenantBrief, TenantDirectory, TenantPolicy, TenantSignup, the two tenant enums
├── notification/  NotificationInboxWriter, InboxEntry, InboxSeverity
├── prediction/    FarmerPredictionQueue
├── observability/ ActivityRecorder, ObservationPolicy, GeoLocator
└── weather/       Weather

platform/src/main/kotlin/com/farmerxential/agri/
├── core/          cross-cutting: security (JWT, Authz, PermissionChecker, TenantContext), config
│   │              (SecurityConfig, WebSocketConfig, WebClientConfig, argument resolvers),
│   │              filter + observability (correlation id, rate limiting, audit, telemetry, geo),
│   │              aspects, exceptions, enums, cache, events, notifications (dispatcher, templates)
├── infra/         adapters to the outside world: database (TenantScopedConnectionFactory, R2DBC
│   │              conversions), redis (Redisson), queue (ML task queue), ml (FastAPI client),
│   │              gis (Sentinel tiles), weather, notifications/outbox, storage
│   │              (pluggable FileStoragePort), websocket, scheduled
└── shared/        constants

app/src/main/kotlin/com/farmerxential/agri/
├── AgriApplication.kt
└── modules/       the 18 features — alerts, audit, auth, crops, dashboard, field, gis,
                   interventions, machinelearning, media, notifications, regions, roles,
                   specialties, systemhealth, tenant, users, weather
```

Each feature follows the same layering: `controller/` (API interface + `impl/`),
`dto/{request,response}`, `domain/{model,port,usecase}`, `data/{entity,repository}`.
`modules/users` additionally nests the `farmers`, `farms`, `extensionagents` and `officeusers`
sub-domains, each with that same shape.

Ports and adapters, taking the `modules/users` slice down into its nested `farms` sub-domain as the
worked example — every arrow points *inward*, at `domain/`:

```mermaid
flowchart TD
    subgraph ctl["users/controller/"]
        api["UsersApi<br/>interface — carries RequestMapping,<br/>PreAuthorize and OpenAPI annotations"]
        impl["controller/impl/UsersController<br/>RestController, implements UsersApi"]
    end

    subgraph dom["domain/ — no Spring Data, no entities, no framework rows"]
        svc["usecase/UsersService, farms/usecase/FarmService<br/>business rules, tenant scoping"]
        port["farms/domain/port/FarmRepositoryPort<br/>interface, speaks domain models only"]
        model["farms/domain/model/Farm<br/>domain model"]
    end

    subgraph dat["farms/data/"]
        adapter["repository/FarmRepositoryAdapter<br/>Component, implements FarmRepositoryPort,<br/>maps entity to domain and back"]
        crud["repository/FarmR2dbcRepository<br/>CoroutineCrudRepository"]
        entity["entity/FarmEntity<br/>one row per record"]
    end

    store[("PostgreSQL over R2DBC")]
    kv[("Redis via Redisson")]

    api -.->|"implemented by"| impl
    impl -->|"depends on"| svc
    svc -->|"depends on"| port
    svc --> model
    adapter -.->|"implements"| port
    adapter --> crud
    crud --> entity
    entity --> store
    adapter -->|"cache adapters only"| kv
```

`domain/` names the port; `data/` supplies it. Nothing in `domain/` imports anything from `data/`,
which is why the service can be unit-tested against a mocked port with no database in the picture.
Details and the full module map: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md#layering-convention).

Other paths of note:

| Path | Contents |
|---|---|
| `app/src/main/resources/db/migration/` | Flyway migrations (`V2`–`V46`) |
| `app/src/main/resources/application{,-dev,-uat,-prod}.yml` | Base config plus per-profile overrides |
| `app/src/test/kotlin/…/architecture/` | `ArchitectureRulesTest` — the layering ledger |
| `docker-compose.yml` / `docker-compose.prod.yml` | Local dev stack / production stack |
| `nginx/` | Production reverse proxy: `nginx.conf` (adds the WebSocket upgrade map) and `default.conf.template` (rendered by envsubst from `$DOMAIN`). Serves plain HTTP until certificates exist — nginx does not obtain them itself |
| `scripts/deploy.sh` | Runs on the VM: pull, restart, health-check |
| `.github/workflows/` | `deploy.yml` (test/build/deploy/rollback), `qodana_code_quality.yml` |

## Testing

```bash
java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain test
```

65 test classes, 278 `@Test` methods, across `:app` and `:platform`. JUnit 5 with MockK;
`WebTestClientIntegrationTest` covers the HTTP layer, `ArchitectureRulesTest` guards the module
boundaries, and the tests under `migration/` drive Flyway over JDBC against a real Postgres.

Benchmarks are excluded by default — they assert wall-clock time, so they fail on a loaded machine
rather than on a regression. Run them deliberately:

```bash
java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test -Pbenchmarks
```

CI runs `gradle test --no-daemon` on every push to `master` and `development` and on PRs into
`master`.

## Deployment

Target: a single GCE VM (`docker compose` + nginx) in `europe-west2`, images in Google Artifact
Registry. Secrets live only in `/opt/agri/.env` on the VM and never pass through CI — see
`.env.prod.example` for the template.

```mermaid
flowchart TD
    dev["push to development"] --> t1["gradle test"]
    t1 --> stop1["stop — no image build,<br/>no cloud credentials ever requested"]

    pr["pull request into master"] --> t2["gradle test"]
    t2 --> b2["docker build"]
    b2 --> stop2["stop — a broken Dockerfile fails<br/>before the merge that would deploy it"]

    master["push to master"] --> t3["gradle test"]
    t3 --> b3["docker build with GIT_SHA baked into build-info.properties"]
    b3 --> wif["authenticate to GCP<br/>keyless, Workload Identity Federation"]
    wif --> push["docker push backend:commit-sha to Artifact Registry"]
    push --> scp

    rb["workflow_dispatch with image_tag"] --> chk["gcloud artifacts docker images describe<br/>tag must already exist, checked before the VM is touched"]
    chk --> wif

    scp["gcloud compute scp --recurse docker-compose.prod.yml, nginx/, deploy.sh"] --> ssh["ssh and run deploy.sh"]

    subgraph vmjob["scripts/deploy.sh, on the VM"]
        pull["install files into /opt/agri, registry login<br/>with the VM metadata token, compose pull"]
        pull --> up["compose up -d --remove-orphans, then image prune"]
        up --> hc{"actuator/health reports UP<br/>within 40 tries at 5s?"}
    end

    ssh --> pull
    hc -->|yes| ok["record a GitHub Deployment as success"]
    hc -->|no| bad["dump the last 60 app log lines, exit 1<br/>job fails, deployment recorded as failure"]
```

The rollback path skips test and build entirely: re-testing current source proves nothing about an
older image, and rebuilding could produce a different artifact than the one that was running. The
deploy steps are gated on `github.ref == refs/heads/master`, not on the event type, so a
`development` push can never reach the VM.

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

`scripts/deploy.sh` installs `docker-compose.prod.yml` and `nginx/` into `/opt/agri`, authenticates
to the registry with the VM's metadata token, pulls, `up -d --remove-orphans`, prunes old images, then
polls `/api/v1/actuator/health` for up to 200s. A build that never reports `UP` fails the job.

Production stack (`docker-compose.prod.yml`):

| Service | Image | Exposure |
|---|---|---|
| `nginx` | `nginx:1.27-alpine` | `:80`, `:443` — the only public ports |
| `app` | Artifact Registry, `${APP_IMAGE}` | compose network only, `replicas: 2`. nginx resolves `app:8080` through Docker's DNS at request time (no `upstream` block, no `container_name`), so both replicas take traffic and `proxy_next_upstream` fails over when one is restarting |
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

[docs/README.md](docs/README.md) is the index. Everything under `docs/` is one of three kinds:

| Kind | Where | Contents |
|---|---|---|
| Reference — current state | `docs/*.md` | [ARCHITECTURE](docs/ARCHITECTURE.md) (layering, module map, multi-tenancy, ML pipeline), [API_REFERENCE](docs/API_REFERENCE.md) (every endpoint), [SECURITY](docs/SECURITY.md) (JWT, RBAC, rate limits, WebSocket auth), [DEPLOYMENT](docs/DEPLOYMENT.md) (env vars, profiles, migrations), [RUNBOOK](docs/RUNBOOK.md) (incidents, deploys, backups, DB access), [FRONTEND](docs/FRONTEND.md) (the companion `agri-ews` app), [CHANGELOG](docs/CHANGELOG.md), [REPO_ABOUT](docs/REPO_ABOUT.md) |
| Diagrams | [`docs/diagrams/`](docs/diagrams/) | System overview, ERD, class diagrams, auth/registration/prediction flows, use cases |
| Point-in-time designs and plans | [`docs/plans/`](docs/plans/) | Design notes, implementation plans and analyses, dated. Accurate as of their date, not maintained |
