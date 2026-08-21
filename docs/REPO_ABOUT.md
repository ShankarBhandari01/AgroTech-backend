# Repo "About" panel — canonical copy

Source of truth for the GitHub About panel of `ShankarBhandari01/AgroTech-backend`.
Keep this file updated when the About panel changes, so it can be reapplied if it is ever reset.

Everything below is derived from `build.gradle.kts`, `app/src/main/resources/application.yml`,
`app/src/main/kotlin/com/farmerxential/agri/modules/`, and `docs/ARCHITECTURE.md`. No invented capabilities.

---

## 1. Description candidates

### A — short (94 chars)

> Multi-tenant agriculture SaaS backend in Kotlin and Spring WebFlux — reactive, R2DBC Postgres.

### B — medium (158 chars) — **recommended**

> Multi-tenant agriculture SaaS backend — farm records, crop health, weather, early-warning risk alerts, ML prediction. Kotlin + Spring WebFlux, R2DBC Postgres.

### C — long (270 chars)

> Multi-tenant agriculture SaaS backend: farmer and farm records, crop health, weather telemetry, early-warning risk alerts, ML vulnerability prediction, Sentinel-2 imagery, RBAC and audit logging. Fully reactive Kotlin + Spring Boot 3 WebFlux on R2DBC Postgres and Redis.

**Recommendation: B.** A says what the stack is but not what the product does — a reader still has to
open the repo. C is accurate but reads as a feature inventory, and GitHub truncates the About panel
in list/search views, so the tail (`RBAC and audit logging…`) is the part most likely to be cut.
B fits the domain and the stack in one line that survives truncation, and pairs with the topics
below, which already carry the fine-grained capabilities (sentinel-2, rbac, websocket) as tags.

---

## 2. Topics

20 tags (GitHub's maximum), all verified against the code:

```
kotlin
spring-boot
spring-webflux
kotlin-coroutines
reactive
r2dbc
postgresql
redis
flyway
multi-tenant
saas
agritech
precision-agriculture
clean-architecture
rbac
jwt
websocket
sentinel-2
geospatial
machine-learning
```

Why each one holds:

| Topic | Evidence |
|---|---|
| `kotlin`, `spring-boot`, `spring-webflux` | Kotlin 2.0 / Spring Boot 3.3.2 / `spring-boot-starter-webflux` |
| `kotlin-coroutines`, `reactive` | `kotlinx-coroutines-reactor`, `suspend fun` throughout, Netty event loop |
| `r2dbc`, `postgresql` | `spring-boot-starter-data-r2dbc` + `r2dbc-postgresql` |
| `redis` | Redisson (sessions, prediction queue, rate limiting, tile cache) |
| `flyway` | `flyway-core` + `flyway-database-postgresql`, migrations `V2..V44` |
| `multi-tenant`, `saas` | `modules/tenant`, tenant-scoped queries, `V5__direct_tenant_scoping.sql` |
| `agritech`, `precision-agriculture` | domain modules: crops, weather, alerts, interventions, regions |
| `clean-architecture` | ports & adapters layering documented in `docs/ARCHITECTURE.md` |
| `rbac`, `jwt` | `modules/roles`, `RbacSecurityAspect`, `PermissionChecker`, jjwt + OAuth2 resource server |
| `websocket` | `infra/websocket/AppNotificationWebSocketHandler.kt`, `RealtimeNotificationPublisher.kt` |
| `sentinel-2`, `geospatial` | `modules/gis/SentinelTileApi`, `sentinel2-api` resilience config, `V8__sentinel_tile_cache.sql` |
| `machine-learning` | `modules/machinelearning`, FastAPI ML client (`fastapi.ml.url`) |

Held back (all true, but they are infrastructure detail rather than what someone searches for; swap
one in only if a listed tag stops applying): `docker`, `github-actions`, `resilience4j`, `prometheus`,
`opentelemetry`, `openapi`, `remote-sensing`, `redisson`, `google-cloud`.

---

## 3. Website field — recommendation: leave it empty

Do **not** put `https://34-142-56-214.sslip.io/api/v1` in the About panel.

- The hostname is derived from the VM's ephemeral public IP. The moment the GCE instance is
  recreated or the IP changes, the About link is dead — and nothing will remind you to fix it.
- It publishes the production IP into repo metadata, which is the one field that travels along with
  forks, transfers, and any future flip to public. Repo metadata is the wrong place to keep a value
  that only `.env.prod` and `docs/DEPLOYMENT.md` need.
- On a private repo the link has no audience: everyone who can see the panel already has the base
  URL from the docs and their environment config.
- The Website field reads as "this project's home page". A raw IP-derived API base URL under an
  sslip.io wildcard signals a temporary box, which undercuts the professional framing the
  description is doing.

Keep the live base URL where it already belongs (`docs/DEPLOYMENT.md`, `.env.prod.example`).
Fill the Website field when a branded domain (or a stable public docs/Swagger page) exists.

---

## 4. Applying it (`gh` CLI)

Not run automatically — run these manually when you want the panel updated.

```sh
# Description (recommended candidate B)
gh repo edit ShankarBhandari01/AgroTech-backend \
  --description "Multi-tenant agriculture SaaS backend — farm records, crop health, weather, early-warning risk alerts, ML prediction. Kotlin + Spring WebFlux, R2DBC Postgres."

# Topics
gh repo edit ShankarBhandari01/AgroTech-backend \
  --add-topic kotlin \
  --add-topic spring-boot \
  --add-topic spring-webflux \
  --add-topic kotlin-coroutines \
  --add-topic reactive \
  --add-topic r2dbc \
  --add-topic postgresql \
  --add-topic redis \
  --add-topic flyway \
  --add-topic multi-tenant \
  --add-topic saas \
  --add-topic agritech \
  --add-topic precision-agriculture \
  --add-topic clean-architecture \
  --add-topic rbac \
  --add-topic jwt \
  --add-topic websocket \
  --add-topic sentinel-2 \
  --add-topic geospatial \
  --add-topic machine-learning
```

Notes:

- `--add-topic` is additive; it never removes existing topics. To drop one: `--remove-topic <name>`.
- To clear the Website field if it was ever set: `gh repo edit ShankarBhandari01/AgroTech-backend --homepage ""`.
- Verify afterwards: `gh repo view ShankarBhandari01/AgroTech-backend --json description,homepageUrl,repositoryTopics`.
