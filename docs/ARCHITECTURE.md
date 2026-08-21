# Architecture

## Build modules

The codebase is three Gradle modules, in dependency order:

| Module | Holds | Depends on |
|---|---|---|
| `:contracts` | The only types features are allowed to meet on: `identity`, `tenant`, `notification`, `prediction`, `observability`, `weather` | nothing — not even `:platform` |
| `:platform` | The foundation: `core/` (security, config, filters, cache, events, notification dispatch), `infra/` (database, redis, queue, ml, gis, weather, storage, websocket, outbox), `shared/` | `:contracts` |
| `:app` | `AgriApplication` and the 18 feature modules under `modules/`. The only module the Spring Boot plugin is applied to, so the only one producing a `bootJar` | `:platform`, `:contracts` |

`:platform` cannot see `:app`, which is the rule this split exists to make unbreakable: foundation
code that needs a feature's data reads it through a contract the feature implements
(`NotificationDispatcher` takes `UserDirectory` and `TenantDirectory`; the WebSocket handler takes
`UserPresence`). `:contracts` depends on nothing so that the foundation can never become a route
between two features.

`ArchitectureRulesTest` (in `:app`, walking all three source roots) asserts the rest against an
exact-match baseline — no foundation → feature references, no cycles in the feature graph, no
`domain` importing `data`, no module reaching into another module's `data`, one spelling per layer,
one type per file, and no `@RestController`/`@Table` in the foundation. Adding a violation fails the
build; so does fixing one without deleting its baseline entry, so the list can only shrink.

## Layering convention

As of 2026-07-26, every feature module under `app/src/main/kotlin/com/farmerxential/agri/modules/<name>/`
follows a full Clean Architecture (ports & adapters) shape — the earlier convention (a plain
`service/` + `repository/` pair reading/returning R2DBC `@Table` entities directly) was replaced
module-by-module in a single pass, verified compiling and green after each module:

- `domain/model/` — plain business classes (e.g. `Farmer`, `Region`, `Tenant`). No Spring, no
  R2DBC, no `@Table`/`@Column` annotations. These are what services, use cases, and controllers
  actually depend on.
- `domain/port/` — repository **interfaces** expressed in terms of domain models
  (`FarmerRepositoryPort`, `TenantRepositoryPort`, ...). This is the dependency-inversion boundary:
  domain/use-case code depends on the port, never on Spring Data or a concrete R2DBC repository.
- `domain/usecase/` — the business logic previously in `service/`, unchanged in behavior but now
  depending on `domain/port` interfaces and working with `domain/model` types instead of entities.
  Kept the `service/` naming pattern (interface + `XyzServiceImpl`) rather than renaming to
  `XyzUseCase` everywhere, to avoid an unnecessary second rename on top of the layering move.
- `data/entity/` — the R2DBC `@Table`-annotated persistence classes (what used to live in
  `infrastructure/database/entity/`, now co-located with the module that owns that table).
- `data/repository/` — the Spring Data `CoroutineCrudRepository` interface (unchanged: still where
  `@Query`-annotated enum-cast/filtered-lookup methods live) **plus** a `XyzRepositoryAdapter`
  (`@Component`) that implements the module's `domain/port` interface by mapping
  entity &harr; domain model on every call. This adapter is the only class in a module allowed to
  import both the domain model and the persistence entity.
- `controller/` and `dto/request|response/` — unchanged in spirit: controllers depend on
  `domain/usecase` interfaces and return `domain/model` types (or DTOs) wrapped in
  `ApiResponse<T>`; DTOs stay distinct from both entities and domain models.

Why the split, concretely: a `FarmerServiceImpl` unit test now mocks `FarmerRepositoryPort` with
zero Spring/R2DBC involved at all (no `Json` codec, no `Persistable` insert-vs-update quirks to
fake); a query filter fix inside `data/repository/` can never accidentally change a domain-facing
method signature, because the port is the only thing outside the module that's allowed to depend
on; and cross-module reads that used to `INNER JOIN users u ON u.id = fp.user_id` to resolve a
tenant now go through the owning module's port (e.g. `AdminDashboardWeatherTodayUseCase` depends on
`RegionRepositoryPort`, not on `RegionR2dbcRepository` directly) — no other module's data layer is
reachable except through its port.

A few deliberate exceptions, not oversights:
- **Join/association tables never got their own domain model** (`user_roles`,
  `role_permissions`, `extension_worker_specialties`). Their operations are exposed as plain
  ID-based methods directly on the owning aggregate's port (e.g.
  `RoleRepositoryPort.assignUserRole(userId, roleId)`,
  `ExtensionWorkerRepositoryPort.assignSpecialty(workerId, specialtyId)`) rather than inventing a
  `{aId, bId, createdAt}` domain object with no real behavior of its own.
- **`FarmerPrediction.input`/`.result` deliberately keep the R2DBC `Json` wrapper type**, not a raw
  `String`, because `PredictionStatusResponse` (a presentation DTO) returns that field directly and
  relies on `Json`'s own Jackson serializer to embed the object structure verbatim — converting to
  `String` there would make Jackson re-escape it as a quoted string literal, a real wire-format
  change. `Json` behaves as an immutable value type in practice, so this is a narrow, documented
  exception rather than a genuine leak of a persistence concern.
- **`User.passwordHash` keeps its `@JsonIgnore`** on the domain model (not just the entity) —
  `POST /auth/register` returns `ApiResponse<User>` directly, so losing that annotation during the
  move would have reintroduced a password-hash-over-the-wire leak.
- **`UserSessionEntity`/`SessionService`/`DeviceSessionService`** (the Redis + Postgres-fallback
  session/JWT-refresh machinery) were deliberately left on the pre-existing interface+Impl pattern
  rather than folded into this pass — self-contained within `auth` with zero cross-module
  consumers, and live security/session-rotation logic, so the risk of a subtle behavioral change
  from touching it further outweighed the architectural-consistency benefit.
- A couple of genuinely dead entities (`FarmersCropsEntity`, `FarmersMlProfileEntity` — declared
  repositories with zero business-logic callers anywhere) were left as-is: there is no real
  behavior to abstract behind a port yet.

Cross-cutting infrastructure lives outside the module tree — and, since the module split, outside
`:app` entirely, in `:platform`:
- `core/config/` — `SecurityConfig`, `JwtDecoderConfig`, `WebSocketConfig`, `WebClientConfig`,
  R2DBC custom conversions, CORS, the `@CurrentUser`/`@CurrentTenant` argument resolvers.
- `core/security/` — `JwtTokenProvider` (mints tokens), `JwtRequestExtractor`,
  `CookieOrHeaderBearerTokenResolver`, `PermissionChecker`, `Authz`, `TenantContext`.
- `core/filter/` and `core/observability/` — every `WebFilter` (middleware):
  `RateLimitingWebFilter`, `TelemetryFilter` (metrics + trace-id propagation),
  `CorrelationIdWebFilter`, `RequestResponseLoggingWebFilter`, `AuditLogWebFilter`, plus the audit
  recorder, redaction and IP→location lookup behind it.
- `core/notifications/` — the channel-agnostic `NotificationDispatcher`, event types and templates.
  Delivery itself is the outbox in `infra/notifications/outbox/`.
- `core/exception/` — `GlobalExceptionHandler` (`@RestControllerAdvice`), mapping domain
  exceptions and validation failures to consistent HTTP responses.
- `core/dto/` — `ApiResponse<T>` and `PagedResponse<T>`, the two generic wrapper types every module
  reuses instead of hand-rolling its own `Paginated<X>` class (four near-identical ones were
  deduplicated into `PagedResponse<T>` this same pass).
- `infra/` — the Redisson-backed prediction queue, the WebSocket notification handler, and the
  outbound HTTP clients for the FastAPI ML service and external weather/earth-observation APIs.
  No longer holds R2DBC entity classes — those moved into each owning module's `data/entity/`.

## Module map

| Module | Responsibility |
|---|---|
| `auth` | Login/register/refresh/logout, `/auth/me`, JWT issuance, self-service and admin session management |
| `users` | Admin-side user CRUD and the admin ranked-farmers/farmer-review view (mounted under `/admin-dashboard`). Nests six sub-domains, each with the full layering shape of its own: `farmers` (farmer profile CRUD, ranked/paginated listing), `farms` (the 1:N farms split out of the farmer profile), `extensionagents` (agronomist profiles, mounted at `/agents`), `officeusers`, `drafts` (an unfinished registration saved as `jsonb` and resumed later, `V45`), `idempotency` (keys that make a retried registration return the farmer the first attempt created, `V46`) |
| `roles` | Roles, permissions, modules, and role-permission assignment. Roles are per-tenant (`V28`) |
| `tenant` | Tenant self-service lookup (`/tenants`), tenant settings, and SUPER_ADMIN/OWNER tenant-manage CRUD (`/admin-dashboard/tenants-manage`) |
| `regions` / `specialties` / `crops` | Global (non-tenant-scoped) reference-data lookup tables, each with its own admin CRUD controller (crops is read-only) |
| `dashboard` | Dashboard-widget reads (stats, active alerts, crop health, weather-today, interventions) and reporting/analytics (`/admin-dashboard/reports/*`) |
| `alerts` | Dedicated `/alerts` CRUD & status transitions (`active` -> `acknowledged` -> `resolved`), backing both standalone alerts management and dashboard widgets |
| `interventions` | `/interventions` CRUD plus the assignment and lifecycle transitions (`V38`), and the repository backing dashboard's intervention widgets |
| `field` | Extension-worker field tracking: shift start/stop with auto-close (`V26`), location trail ingestion (`/field/locations`), and the admin live/shift/trail views under `/admin-dashboard/field` |
| `media` | Uploaded media: `/files/{key}` retrieval, EXIF/GPS extraction for farm-photo location verification (`V19`), and the scheduled cleanup of unpromoted staging files |
| `notifications` | The in-app inbox (`V39`): list, unread count, mark read / read-all, delete, plus the retention sweep. Delivery to email/SMS is the platform outbox, not this module |
| `gis` | Sentinel-2 tile proxy (`/gis/sentinel/tiles/{z}/{x}/{y}.png`) over a Redis-backed tile cache (`V8`) |
| `audit` | Self-service tenant-scoped audit log (`/audit-logs`) and the admin-wide audit/user-activity views (`/admin-dashboard/audit-logs`, `/admin-dashboard/users/{id}/activity`) |
| `machinelearning` | Coldstart and farmer-risk prediction job enqueue/status, backed by a Redisson queue consumer that calls the external FastAPI ML service |
| `weather` | Current-weather and soil-telemetry lookups, backed by external weather/earth-observation API clients |
| `systemhealth` | A lightweight `/health` endpoint (uptime, memory, thread count) — separate from Spring Boot Actuator's own `/actuator/health` |

## Multi-tenancy

**The tenant comes from the JWT, never from the client.** `@CurrentTenant` resolves the
authenticated token's `tenantId` claim first and falls back to the `X-Tenant` header only for
requests that legitimately have no token yet — login and self-registration. A divergence between
the two on an authenticated request is logged and ignored. Before that ordering existed, a user
holding a valid token for tenant A could send `X-Tenant: B` and have every `@CurrentTenant`
endpoint operate on tenant B.

**Isolation is enforced by Postgres, not by remembering a `WHERE` clause.**
`TenantScopedConnectionFactory` wraps the R2DBC connection factory and, on every connection it
hands out, runs a single `set_config('app.tenant_id', …), set_config('app.platform_scope', …)`
statement. Row-level security policies on each table (`V32`–`V37`, extended by `V40`–`V41`) read
those settings, so a query that forgets its tenant predicate returns nothing rather than another
tenant's rows. Both values are rewritten on every borrow — a pooled connection must never carry
either over to its next borrower — and a connection that could not be stamped is closed rather
than returned to the pool.

This only works because the application connects as `agri_app`, a role that is neither a superuser
nor `BYPASSRLS` (`V31`, granted LOGIN in `V35`). A superuser bypasses every policy unconditionally,
which produces a green build, a passing suite, and zero isolation. Flyway keeps connecting as the
schema owner so migrations can still run DDL the app itself must not.

**Background work has no request and no security context**, so `TenantContext.withTenant(…)` states
the tenant explicitly for queue consumers, event listeners and scheduled jobs; the value rides the
Reactor context, which is what survives the hop into R2DBC. There is deliberately no ambient
default and no "system tenant" — work that genuinely spans tenants (the outbox sweeper, media
cleanup, shift retention) uses the explicit platform-scope escape hatch instead of borrowing an
identity that would hide what it is.

Regions, specialties, and crops are deliberately **not** tenant-scoped — they are global lookup
tables, matching the original NestJS `AdminDashboardRepository` design.

## Enum columns

Several Postgres enum types (`tenant_status`, `tenant_type`) are read natively via a registered
`EnumCodec` (see `R2dbcCustomConversionsConfig`), but **writing** them through Spring Data's
generic `CoroutineCrudRepository.save()` silently fails — Spring Data's own enum-to-String
conversion strips the type information the codec needs, and Postgres rejects the resulting
`character varying` parameter against an enum column. The fix used throughout is a raw `@Query`
with an explicit `CAST(:param AS enum_type)` for any insert/update touching an enum column (see
`TenantR2dbcRepository.insertTenant`/`updateTenantRow`) — confirmed by hitting this exact failure
live against both the original `/tenants` endpoint and the newer tenant-manage endpoints.

## ML prediction pipeline

1. A controller (`PredictionController`, or `RegisterUserUseCase` in `users` firing one
   automatically after farmer registration, through the `contracts.prediction.FarmerPredictionQueue`
   interface rather than depending on `machinelearning` directly) enqueues a prediction: a
   `FarmerPrediction` domain object is inserted (via `FarmerPredictionRepositoryPort`) with status
   `QUEUED`, and the job is published onto a Redisson-backed queue (`infra/queue`).
2. `PredictionQueueConsumer` polls the queue continuously from an `ApplicationReadyEvent` listener,
   picks up jobs, and marks the row `RUNNING`.
3. It calls the external FastAPI ML service (`FastApiMlClient`) — `/predict/coldstart` or
   `/predict/farmer` depending on job type — wrapped in resilience4j `@CircuitBreaker`/`@Retry`/
   `@Bulkhead`, plus a **programmatic** `TimeLimiter` (the `@TimeLimiter` *annotation* does not
   work on Kotlin suspend functions — see SECURITY.md).
4. On success or failure the row is updated (`COMPLETED`/`FAILED`) with the result or error, and a
   WebSocket notification is broadcast via `AppNotificationWebSocketHandler`, filtered to the
   job's own tenant.
5. `GET /ml/predict_status/{jobId}` lets a client poll the row directly instead of relying solely
   on the WebSocket push (which is served at `/ws/notifications`).
6. `StrandedPredictionReaper` marks any row that has sat un-progressed past
   `ml.stranded-after-minutes` as failed — a worker that dies mid-job would otherwise leave the UI
   spinning for ever.

Weather and earth-observation data (Sentinel-2, CHIRPS, SoilGrids, GDO, NASA POWER) follow the
same resilience4j pattern independently, called on-demand rather than through the job queue.
