# Changelog — this session

Organized by theme rather than chronologically.

## Admin-dashboard data-shape fixes, session consolidation & OOP refactor (2026-07-30)

Fixes for the admin dashboard where the UI showed blank/"Unknown" data or crashed, plus the
interface-based cleanup of the queue/notification/GIS layers.

- **Ranked farmers now carry identity (single JOIN, no N+1)**: `GET /admin-dashboard/farmers/ranked`
  returns `RankedFarmerResponse` from one `farmer_profiles ⨝ users` query
  (`findFilteredRankedFarmersWithUser`) — `id`=userId plus `firstName/lastName/email/phone/address`
  alongside the profile fields. Previously it returned the bare `farmer_profiles` row, so the list and
  side panel showed "Unknown / no name / N/A".
- **User directory shows roles**: `GET /admin-dashboard/users` returns `AdminUserResponse` with
  `roles: [{name}]`, enriched via one batched `findRoleNamesByUserIds` query (no N+1). The Roles
  column was empty before; the frontend also crashed on `user.roles.map` (guarded).
- **Roles carry their permissions**: `GET /admin-dashboard/roles` returns `AdminRoleResponse` with
  `rolePermissions: [{permissionId, permissionName}]`, so the permission matrix reflects what's
  assigned. Assign is now **idempotent** (`INSERT … ON CONFLICT DO NOTHING`) — re-assigning no longer
  throws a duplicate-key 500; DB constraint violations map to a clear **409** (not a generic 500).
- **Consistent envelopes**: `roles` / `permissions` / `modules` / `roles/{id}/permissions` now return
  `ApiResponse<List<…>>` like every other endpoint (they returned bare JSON arrays before, so the
  client's `res.data.data` was undefined).
- **Settings persist fully**: `UpdateTenantSettingsRequest` + `TenantSettingsService` now map the
  entire settings surface (timezone, thresholds, all notification/security/integration toggles,
  session-timeout, …) — previously only 5 fields were accepted and the rest were silently dropped.
- **Session store consolidated**: removed the legacy per-userId `SessionService` /
  `SessionController` (`/sessions/{userId}`) / `UserSessionInfo`; `DeviceSessionService` is now the
  single source of truth. Login no longer double-writes. Admin `/admin-dashboard/sessions` + `/online`
  and self-service `/auth/sessions*` all read the device store (`DeviceSessionInfo`).
- **WebSocket token off the URL**: the notifications WS now authenticates via the
  `Sec-WebSocket-Protocol` header (`["access_token", <jwt>]`) instead of `?access_token=` (query
  params leak into logs/history); legacy query param still accepted.
- **OOP / DIP cleanup**: the queue and GIS layers now expose interfaces and hide implementations —
  `MlTaskQueue`/`PredictionTaskPublisher` (impl `RedissonMlTaskQueue`/`PredictionTaskProducer`,
  `internal`), `RealtimeNotificationPublisher` (impl `AppNotificationWebSocketHandler`), and
  `EarthObservationService` (impl `EarthObservationServiceImpl` under `gis/impl`, `internal`).
  Consumers depend only on the abstractions.
- **Tests**: added/updated unit tests — `TenantSettingsServiceTest` (full-field + partial update),
  `UsersServiceTest` (role enrichment + JOIN passthrough), `RolesServiceTest`
  (`getAllRolesWithPermissions` grouping); fixed `AuthServiceTest`/`RedissonQueueServiceTest` for the
  refactors and removed the obsolete `SessionServiceTest`.

## Reactive security Authz refactoring & complete Alerts module (2026-07-30)

- **Centralized Pre-Authorization (`Authz.kt`)**: Added compile-time `Authz` constants for all permission gates (`CROPS_READ`, `ALERTS_READ`, `ALERTS_MANAGE`, `AUDIT_READ`, `REPORTS_READ`, `DASHBOARD_READ`, `SETTINGS_READ`, `ROLES_READ`, `MAP_READ`) to replace SpEL inline strings across controllers. This resolves Spring WebFlux SpEL evaluation errors when combining role-based and reactive permission checks. Verified via `AuthzRoleValidator` at startup.
- **Alerts Module REST Surface (`AlertsController`)**: Implemented `AlertsController` with endpoints for listing active/all tenant alerts (`GET /alerts`), fetching by ID (`GET /alerts/{id}`), creating alerts (`POST /alerts`), updating alert status (`PATCH /alerts/{id}/status`), and deleting alerts (`DELETE /alerts/{id}`).
- **Frontend DTO Parity**: Ensured `AlertResponse` uses `@get:JsonProperty` for snake_case field serialization (`region_id`, `region_name`, `affected_farmers`, `affected_hectares`, `issued_at`, `expires_at`, `assigned_to`, `risk_score`) matching the Next.js `agri-ews` frontend `Alert` contract.

## Sentinel-2 interactive globe — P1/P2 tile endpoint (2026-07-27)

First slice of the interactive Sentinel globe (design in `docs/plans/SENTINEL_GLOBE_PLAN.md`). Added a Kotlin
XYZ tile endpoint that renders Sentinel-2 imagery on demand by proxying the CDSE Sentinel Hub
Process API:

- `infra/gis/SentinelTileService.kt` — cached OAuth token (refreshed once near its ~1h expiry, since
  the CDSE token endpoint is rate-limited), `tileBbox3857` (XYZ→EPSG:3857), Process API request
  assembly, and four layer evalscripts (truecolor / NDVI / NDWI / falsecolor, all alpha-masked via
  `dataMask`). Returns a transparent PNG when `external.sentinel.*` is unconfigured or on error, so
  the globe composites cleanly.
- `modules/gis/controller/SentinelTileController.kt` — `GET /gis/sentinel/tiles/{z}/{x}/{y}.png?layer&date`,
  role-gated ADMIN/SUPER_ADMIN, `Cache-Control: public, max-age=3600`.
- `CookieOrHeaderBearerTokenResolver` extended to accept the JWT as an `access_token` query param on
  `/gis/sentinel/tiles/…` (Cesium fetches tiles as header-less image URLs) — the same mechanism the
  notifications WebSocket already uses.

**P3 tile cache (same day):** `sentinel_tile_cache` (migration `V8`) + `SentinelTileCacheRepository`
(raw `DatabaseClient`, composite key z/x/y/layer/end-date, BYTEA↔ByteBuffer). `renderTile` now checks
the cache first and stores only successful renders (never the transparent fallback), so a globe pans
without re-billing processing units for tiles already seen. `Cache-Control` on the endpoint lets a
CDN layer in front later.

Compiles clean. Live rendering is blocked on **P0** (a CDSE account + `external.sentinel.*` creds);
until then the endpoint returns transparent tiles by design. Still open in P3: min-zoom floor +
per-user rate limit. This is the map-visualisation path — separate from the ML feature path.

**P4 frontend globe (agri-ews, same day):** Cesium + Resium added; a `/dashboard/globe` route with
`SentinelGlobe.tsx` (dynamic, ssr:false) renders a no-Ion 3D globe on an OpenStreetMap base, overlays
the Sentinel tile endpoint as a `UrlTemplateImageryProvider` (WebMercator, `access_token` query
param), and provides layer/date/opacity controls, the 37 seeded regions as clickable point entities,
and a click-to-pick coordinate handler. Cesium runtime assets are copied to `public/cesium` on
`postinstall` (`scripts/copy-cesium.mjs`, gitignored).

**P5 click-to-analyze (same day):** globe clicks now run the coldstart prediction and stream the
result into a panel, via a new shared `usePredictionJob` hook (`src/lib/hooks/usePredictionJob.ts`)
— extracted so the globe and the crop-health analyzer share one implementation (case-insensitive
status match, listener cleanup on completion/new-run/unmount). A `/dashboard/globe` sidebar link was
added (no permission gate — the globe is role-authorized like the rest of the dashboard, so it stays
visible for admins whose fine-grained perms aren't seeded). Frontend `tsc --noEmit` clean.

**P3 hardening (same day):** min-zoom floor (z6–z15 — below/above returns a transparent tile without
touching Sentinel Hub or the cache; the Cesium provider's `minimumLevel` matches) and a per-user
token-bucket rate limiter (`SentinelTileRateLimiter`, 240-tile burst / 60-per-sec refill; the tile
endpoint returns 429 with `no-store` on exceed so a throttled blank never gets cached as real
imagery). Backend `compileKotlin` + frontend `tsc` clean.

The Sentinel globe feature (P1–P5 + P3 hardening) is now complete pending **P0** (CDSE creds for live
imagery).

## P7 — real Sentinel indices into ML inference + analyzer de-dup (2026-07-27)

**Real spectral indices (FastAPI `argotech-ai`).** The coldstart inference service now pulls real
NDVI/NDWI/EVI from the CDSE Sentinel Hub **Statistical API** instead of synthesising them:
- New `service/sentinel_client.py` (`SentinelClient` singleton) — cached OAuth token, Statistical-API
  request over a ~500 m AOI / trailing 30-day window, aggregated band means, graceful `None` when
  unconfigured or no cloud-free scene. Config added to `core/config.py` (`SENTINEL_*`, CDSE
  defaults). Uses `requests` off the event loop via `run_in_threadpool`.
- `PredictionsService._calculate_spatiotemporal_indices` split into `_resolve_spatiotemporal_indices`
  (real-first, async) + `_synthetic_indices` (fallback) + shared `_canopy_status`; every result now
  carries a `source` flag (`sentinel-2` / `modelled`), surfaced on the response's
  `SpatiotemporalIndices.source`.
- **Impact:** in cold-start mode `_map_features` already derives the model's `yield_value` and
  `asset_score` from NDVI/EVI, so real indices now genuinely move the risk score for the
  globe/analyzer path — not just the displayed numbers. (Adding NDVI as a *direct* model feature +
  retrain is still a future enhancement.) Degrades to synthetic when creds/scene are missing.

**Analyzer de-dup (agri-ews).** The crop-health "Custom Field Analyzer" was rewritten onto the shared
`usePredictionJob` hook — deleting its bespoke socket wiring and, notably, its **2500 ms mock-data
fallback** (the last path that fabricated a fake "completed" result). It now shows real WS results or
an honest failure. Frontend `tsc` clean; Python `py_compile` clean.

**NDVI/NDWI/EVI as direct model features.** `FEATURES` grew from 24 → 27 (spectral indices appended);
`train_real_production_model.py` writes them into each training record, and
`PredictionsService._map_features` passes them at inference — so the indices move the risk score in
*all* modes, not just the coldstart yield/asset proxies. **Forward-compatible, no lockstep retrain
needed:** `ModelManager` now reindexes each prediction's input to exactly the loaded model's
`feature_names_in_`, so the current 24-feature `.pkl` transparently ignores the three new columns and
a retrained 27-feature model picks them up automatically — no "X has 27 features, expected 24" crash
either way (verified end-to-end: 27-col input → 24-col model → prediction succeeds). Running
`python train_real_production_model.py` (in the 3.9 venv) is now an *optional upgrade*, not a
prerequisite; it overwrites the git-tracked ~59 MB artifacts and makes ~600 Open-Meteo archive calls.

**Startup-crash fix.** `sentinel_client.py` used PEP 604 `dict | None` unions, which crash on the
inference service's **Python 3.9** at import — so the whole FastAPI app failed to boot. Added
`from __future__ import annotations` to defer annotation evaluation. App now imports/boots clean
(`py_compile` + live import verified).

## Realtime + dashboard contract fixes (2026-07-27)

Frontend (`agri-ews`) and this backend were verified end-to-end against each other. Several
frontend↔backend contract mismatches were making the dashboard render blank and realtime updates
flap. Fixed:

- **Blank dashboard (all sections hidden).** The dashboard page gated every section with
  `<PermissionGuard resource="alert|report|crop" action="read">`, but (a) those fine-grained
  permission strings are never seeded/granted to the ADMIN role, and (b) `useRBAC.hasPermission`
  read `roles[].rolePermissions` and detected super-admin via `roles[].role.name` — neither matches
  the real `GET /auth/me` shape (`roles: [{ name, permissions: [{ name }] }]`), so **every** check
  (even SUPER_ADMIN) returned false and the whole page went white. The dashboard is authorized by
  **role** on the backend (`DashboardController` is `@PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")`),
  so the frontend now gates sections with a new `<RoleGuard roles={['ADMIN','SUPER_ADMIN']}>`.
  `hasPermission` was also corrected to the real `/auth/me` shape (reads `permissions`, super-admin
  via `name`) so the remaining `<PermissionGuard>` surfaces (users/farmers/roles/settings — whose
  permissions *are* seeded, plural `resource:action`) work too. **One convention:** role-gating for
  role-authorized surfaces, plural `resource:action` for permission-authorized ones.
- **WebSocket "connected → disconnected" flapping.** `AuthGuard`'s presence effect was keyed on the
  `user` object and disconnected the (singleton) socket in its cleanup; TanStack Query hands back a
  new `user` reference on every refetch/refocus, so the socket was torn down and reopened
  constantly, dropping every consumer's subscription. Now keyed on a stable `isAuthed` boolean
  (connect once on login), with teardown moved to `useLogoutMutation`.
- **`predictionCompleted` never fired.** The backend emits **lowercase** status
  (`PredictionStatus.dbValue`), but `socket.service.ts` dispatched `predictionCompleted` only on
  `status === "COMPLETED"`. Now matches case-insensitively.
- **Per-region crop health.** `GET /admin-dashboard/crop-health` previously returned only the
  tenant-wide aggregate (`CropHealthMetrics`), but the frontend renders a per-region matrix/map.
  Added a joined region-level read (`crop_health` → `regions`/`crops`, tenant-scoped) exposed as a
  `cropHealth[]` array on the same response (snake_case item fields to match the frontend). See
  `API_REFERENCE.md` → Dashboard widget response shapes. New: `CropHealthRegionRow` (R2DBC
  projection), `RegionCropHealth` (domain), `CropHealthRepositoryPort.findRegionCropHealthForTenant`,
  `CropHealthRegionItem` (response).
- **Per-region weather.** `GET /admin-dashboard/weather-today` previously returned a single
  `TodayWeatherSummary`; the dashboard weather grid / crop-health map want per-region rows. It now
  also returns a `weather[]` array (new `WeatherRegionItem`, snake_case) fetched concurrently from
  Open-Meteo across all regions (capped at 12, already circuit-broken with a fallback), with the
  top-level fields kept as the averaged aggregate. Open-Meteo only gives a current reading, so
  `temperature_min/_max` are a ±3 °C diurnal band. `AdminDashboardWeatherTodayUseCase` now iterates
  regions (they aren't tenant-scoped in the schema) instead of one `findFirstForTenant` region.
- **Frontend contract adaptations.** Crop-health page now reads active alerts off the hook's
  `select` output (`.active`) instead of a non-existent `.activeAlerts`, and maps region markers off
  the backend's flat `latitude`/`longitude` instead of a non-existent `coordinates` object.

- **Seeded all 37 Nigerian regions** (`V7__seed_nigeria_regions.sql`) — the 36 states + FCT, each
  with its capital-city coordinates (WGS84), official geopolitical zone as `district`, and official
  land area (km²×100) as `area_hectares`. Coordinates/zone/area are authentic (Wikipedia "States of
  Nigeria"). `farmers_count` uses the NBS National Agricultural Sample Census (NASC) 2022
  agricultural-household figures — but only four states are published in public NASC summaries (Kano
  2.4m, Kaduna 2.0m, Ekiti 478k, Bayelsa 335k); the rest are seeded `0` (pending the verified NASC
  per-state table, which lives only in NBS's full report) rather than estimated. Idempotent
  (insert-if-name-absent), so it's safe against a DB that already holds some regions.

All backend changes verified: `compileKotlin` BUILD SUCCESSFUL; frontend `tsc --noEmit` clean.

## Clean Architecture conversion (2026-07-26)

Every feature module converted from a plain `service/`+`repository/` pair (reading/returning
R2DBC entities directly) to full ports & adapters: `domain/model` (plain business classes),
`domain/port` (repository interfaces), `domain/usecase` (business logic, depends only on the
port), `data/entity` (the R2DBC `@Table` class, moved out of the old shared
`infrastructure/database/entity/`), `data/repository` (the Spring Data interface plus a
`XyzRepositoryAdapter` implementing the port). See `ARCHITECTURE.md`'s "Layering convention" for
the full shape, the deliberate exceptions (join tables, `FarmerPrediction`'s `Json` fields,
`User.passwordHash`'s `@JsonIgnore`), and what was consciously left out of scope
(`UserSessionEntity`/session machinery, two genuinely dead entities). `common/` and
`infrastructure/` renamed to `core/`/`infra/` in the same pass. Verified compiling + full test
suite green + live app boot + smoke-tested endpoints after every module.

Two real bugs surfaced and fixed along the way:
- **Inconsistent multi-tenancy**: `farmer_profiles`, `extension_worker_profiles`,
  `office_user_profiles` only carried `tenant_id` transitively (via a join through
  `users.tenant_id`); `farmer_predictions` had the column but nullable/unenforced. Flyway
  `V5`/`V6` added `tenant_id NOT NULL` + FK + index directly to all four (matching the
  Shopify-`shop_id`-style pattern used by every other multi-tenant table here), backfilled
  cleanly, and every join-based repository query was rewritten to filter on the direct column.
- **`RolesController` had no class-level `@PreAuthorize`** and only 2 of its 8 routes had any
  guard at all — since this backend's exchange-level security is deliberately `permitAll`
  everywhere, role/permission/module creation and listing were reachable by any caller, including
  unauthenticated ones. Also mounted at a bare `/roles` instead of Nest's real `/admin-dashboard`
  prefix (the frontend had been adapted to call the wrong path rather than the backend being
  fixed). Both corrected; Nest's permission auto-seeding (`resource:action` matrix, ported to
  `RolesServiceImpl.getAllPermissions()`) was also missing and has been added.

## Endpoint parity (NestJS → Kotlin port)

- Roles/permissions, farmer CRUD, extension-worker/user endpoints, farmer-linked ML prediction +
  job status polling, admin session management.
- Tenant management CRUD, regions/specialties/crops CRUD, and dashboard reports endpoints — all
  originally added to a single `DashboardController`, later split out (see "Architecture
  restructuring" below) once it had grown into a god-class covering unrelated concerns.
- `RegisterUserRequest<T>` made generic to mirror the original `RegisterDto<T>`, with a role-based
  profile-creation switch-case in `RegisterUserUseCase` (controller → usecase → service → repo).
- `/auth/me` rebuilt around a single Postgres function (`get_current_user_profile`) instead of
  several sequential repository calls, returning the full joined shape (tenant, roles+permissions,
  extension-worker/farmer/office profile) in one round trip; login kept deliberately minimal
  (`{token, refreshToken}` only), matching the real `authenticate_user()` Postgres function this
  was built against.

## Security hardening pass

- Replaced a hand-rolled JWT/RBAC layer with Spring Security's native OAuth2 Resource Server +
  `@EnableReactiveMethodSecurity`/`@PreAuthorize`.
- Full standard JWT claim set (`sub`/`iss`/`aud`/`iat`/`nbf`/`exp`/`jti`), enum-based role handling
  (no string literals).
- Jakarta Bean Validation on request DTOs, with a dedicated `WebExchangeBindException` handler
  returning per-field error messages.
- Sanitized the generic exception handler (stopped leaking `ex.message` to clients).
- WebSocket handshake authentication + tenant-scoped broadcast filtering (previously fully open).
- Actuator lockdown (`health`/`info` public, everything else admin-only).
- Redis-backed rate limiting (IP-keyed for public auth routes, user-keyed otherwise).
- JWT secret fail-fast outside the `dev` profile (rejects both a missing secret and the literal
  shipped dev value).
- resilience4j `Bulkhead` + `TimeLimiter` added alongside the existing `CircuitBreaker`/`Retry` —
  in the process, found and fixed two real bugs: `@TimeLimiter` doesn't work on Kotlin suspend
  functions at all (moved to the programmatic `executeSuspendFunction` API), and fallback methods
  needing the original call's arguments could never be resolved by resilience4j's reflection-based
  matcher for suspend originals (fixed by invoking fallbacks directly from `catch` blocks).
- Fixed MDC trace-ID propagation across Reactor's thread hops (`Hooks.enableAutomaticContext
  Propagation()` + a registered `ThreadLocalAccessor`) — trace IDs were silently empty on every log
  line except the one filter that computed them.
- Added `Content-Security-Policy` and explicit HSTS headers, plus `server.forward-headers-strategy`
  for `uat`/`prod` (without it, HTTPS is never detected behind a reverse proxy and HSTS silently
  never fires).
- Fixed a log-injection vulnerability (CWE-117): client-supplied trace/correlation-id headers were
  fed into MDC/logs with zero validation.
- Confirmed via live testing that the app already uses parameterized queries exclusively (no
  string-interpolated SQL anywhere) — not vulnerable to classic SQL injection.

## Architecture restructuring

- DTOs moved out of inline service/controller files into per-module `dto/request/`/`dto/response/`
  packages.
- WebFilters (middleware) consolidated from three scattered locations into `common/filter/`.
- The former `DashboardController` — which had accumulated tenant settings, tenant management,
  regions/specialties/crops CRUD, audit logs, and reports/analytics all in one class — split into
  properly domain-owned controllers: tenant settings/management into `modules/tenant/`,
  regions/specialties/crops into their own modules, audit views into `modules/audit/`, leaving
  `DashboardController` scoped to genuine dashboard-widget reads and reporting. URL paths were kept
  identical throughout, verified live against every moved route.
- Every business-logic `@Service` class converted to an interface + `XyzServiceImpl`
  implementation pattern, so controllers and other services depend on abstractions, not concrete
  classes (infrastructure/singleton components with no real polymorphism need — e.g. the Redisson
  queue service, the ML batch-inference cron runner — were deliberately left as-is).
- Found and fixed a real, pre-existing bug during this work: `CoroutineCrudRepository.save()`
  silently failed to write Postgres enum columns (`tenant_status`/`tenant_type`) — Spring Data's
  own enum-to-String conversion stripped the type information the registered `EnumCodec` needed.
  Fixed with explicit `CAST(:param AS enum_type)` raw queries for every insert/update touching an
  enum column.

## Frontend fixes (agri-ews)

- Fixed a live, reachable bug: token refresh was reading the rotated token from the wrong response
  shape, meaning every user was silently logged out whenever their access token expired.
- Fixed request/response shape mismatches against the real (redesigned) backend contracts: register
  route + role field shape, self-service session routes, dashboard summary paths + envelope,
  roles/permissions route prefix, tenant settings path, farmer-create request shape, farmer-list
  pagination envelope.
- `useRegisterMutation` was silently dropping `userProfile` from its payload — fixed.
- `Sidebar.tsx` read the wrong path for a user's role name (`user.roles[0].name` instead of
  `user.roles[0].role.name`) — fixed.
- Restructured the auth/data-fetching architecture: every backend call now goes through a generic
  server-side proxy Route Handler; the session token moved from a shared httpOnly cookie to
  per-tab `sessionStorage`, enabling two different logged-in users in two different browser tabs.
- Redesigned the brand logo/wordmark as a tightly-cropped SVG (the previous PNGs had the actual
  visible content confined to a small corner of a much larger padded canvas, so the wordmark
  shrank to near-illegibility at the small sizes the UI actually renders it at).
- Extracted a shared `SlideOverPanel` component after finding two ~600-line modals
  (`WorkerProfileModal`, `UserModal`) that had independently hand-rolled an identical drawer
  scaffold with fixed non-responsive padding.

## Known gaps / deferred work

- **Self-service multi-device session management** (`GET/DELETE /auth/sessions`, matching the
  original NestJS `AuthController`'s per-session Redis-set-backed tracking with a durable
  `user_sessions` Postgres fallback) was identified as a genuine parity gap late in this session
  and is being implemented as a follow-up — the Kotlin backend currently has only a single
  refresh-token slot per user, not per login/device.
- Idempotency keys on mutating endpoints, full Micrometer Tracing + OpenTelemetry configuration,
  `@Cacheable` on hot reads, `@ConfigurationProperties` migration off scattered `@Value`
  injections, real `@SpringBootTest` integration tests, and a data-driven DB index review were all
  explicitly scoped out of the hardening pass as follow-on work.
- Four more frontend modals sharing the same drawer pattern as `SlideOverPanel` were left
  unconverted (mechanical repeats of the same refactor).
