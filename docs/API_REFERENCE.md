# API Reference

All paths below are relative to the WebFlux base path **`/api/v1`** (e.g. `POST /auth/login` is
actually `POST /api/v1/auth/login`). Every response is wrapped as `ApiResponse<T>`:
`{ "success": boolean, "message": string, "data": T | null }`.

Authentication: a JWT is accepted either as `Authorization: Bearer <token>` or via the
`accessToken` httpOnly cookie. Tenant-scoped endpoints additionally require an `X-Tenant: <slug>`
header. Role requirements below refer to `@PreAuthorize` checks; endpoints with no role listed
are open to any authenticated caller (or public, as noted).

## Auth — `AuthController` (`/auth`)

| Method | Path | Auth | Body | Notes |
|---|---|---|---|---|
| GET | `/auth/me` | authenticated | — | Full current-user profile: tenant, roles+permissions, extension-worker/farmer/office profile — backed by a single `get_current_user_profile` Postgres function |
| POST | `/auth/login` | public | `LoginRequest{email, password, remember?}` | Returns `{token, refreshToken}` only (deliberately minimal) |
| POST | `/auth/refresh` | public | reads `refreshToken` cookie | Returns rotated `{token, refreshToken}` |
| POST | `/auth/register` | public | `RegisterUserRequest<T>{firstName, lastName, email, phone, address?, password, roles[], userProfile?}` | `userProfile` shape depends on `roles` (farmer profile, extension-worker profile, etc.) — resolved by a role-based switch-case in `RegisterUserUseCase` |
| POST | `/auth/logout` | any | — | Clears access/refresh cookies, revokes the session |

## Self-service sessions — `SessionController` (`/sessions`)

| Method | Path | Auth | Notes |
|---|---|---|---|
| GET | `/sessions/{userId}` | authenticated, ownership-or-admin | Caller must own the session or hold ADMIN/SUPER_ADMIN |
| DELETE | `/sessions/{userId}` | authenticated, ownership-or-admin | Revokes the session |

## Admin sessions — `AdminSessionController` (`/admin-dashboard`)

| Method | Path | Role | Notes |
|---|---|---|---|
| GET | `/admin-dashboard/sessions` | ADMIN, SUPER_ADMIN | Lists every active session |
| DELETE | `/admin-dashboard/sessions/{userId}` | ADMIN, SUPER_ADMIN | Force-revoke a user's session |
| GET | `/admin-dashboard/online` | ADMIN, SUPER_ADMIN | List of currently-online user IDs |

## Users — `UsersController` (`/admin-dashboard`, class-level ADMIN/SUPER_ADMIN/OWNER)

| Method | Path | Role override | Body | Notes |
|---|---|---|---|---|
| GET | `/admin-dashboard/users` | — | — | Paginated (`page`,`limit`,`status?`,`search?`) |
| GET | `/admin-dashboard/users/{id}` | — | — | |
| POST | `/admin-dashboard/users` | — | `RegisterUserRequest<*>` | |
| PATCH | `/admin-dashboard/users/{id}` | — | `UpdateUserRequest{firstName?, lastName?, phone?, address?}` | |
| PATCH | `/admin-dashboard/users/{id}/status` | — | `UpdateUserStatusRequest{status}` | |
| DELETE | `/admin-dashboard/users/{id}` | — | — | |
| GET | `/admin-dashboard/farmers/ranked` | ADMIN, SUPER_ADMIN, EXTENSION_WORKER, OFFICE_USER, OWNER | — | Paginated, filters: `lga?`,`status?`,`isHighRisk?` |
| PATCH | `/admin-dashboard/farmers/{id}/review` | — | `UpdateFarmerStatusRequest{status, reason?}` | Approve/reject a farmer's verification |

## Farmers — `FarmerController` (`/farmers`)

| Method | Path | Body | Notes |
|---|---|---|---|
| GET | `/farmers` | — | `page`,`limit` — streams `Flow<FarmerProfileEntity>` |
| GET | `/farmers/pagination` | — | Same, wrapped in `ApiResponse<PaginatedFarmers>` |
| POST | `/farmers` | `CreateFarmerRequest{firstName, lastName, email, phone, address?, password, profile: CreateFarmerProfileRequest}` | `profile` has ~15 optional fields (location, farmSize, state, lga, gender, householdSize, dependents, educationLevel, landTenure, incomeBand, marketAccess, distanceToMarket, ...) |
| GET | `/farmers/{userId}` | — | |
| PUT | `/farmers/{userId}` | `UpdateFarmerProfileRequest` (same optional fields as profile above) | |
| DELETE | `/farmers/{userId}` | — | |
| PATCH | `/farmers/{farmerId}/status` | `UpdateFarmerStatusRequest{status, reason?}` | |

## Alerts — `AlertsController` (`/alerts`)

| Method | Path | Auth / Role | Body | Notes |
|---|---|---|---|---|
| GET | `/alerts` | Authz.ALERTS_READ | — | All alerts for tenant. Optional query param `activeOnly=true` filters to active/acknowledged alerts only. |
| GET | `/alerts/{id}` | Authz.ALERTS_READ | — | Get single alert details by ID. |
| POST | `/alerts` | Authz.ALERTS_MANAGE | `CreateAlertRequest{regionId?, level?, type, title, description?, affectedFarmers?, affectedHectares?, crop?, expiresAt?, assignedTo?, riskScore?}` | Create alert for tenant. |
| PATCH | `/alerts/{id}/status` | Authz.ALERTS_MANAGE | `UpdateAlertStatusRequest{status}` | Update alert status (`active` \| `acknowledged` \| `resolved`). |
| DELETE | `/alerts/{id}` | Authz.ALERTS_MANAGE | — | Delete alert. |

## Extension workers — `ExtensionWorkerController` (`/agents`)

| Method | Path | Body | Notes |
|---|---|---|---|
| GET | `/agents` | — | All workers |
| POST | `/agents/create-agent` | `CreateExtensionWorkerRequest{firstName, lastName, email, phone, address?, password, userProfile: ExtensionWorkerProfileRequest{regionId, activeCases?, specialtyIds?}}` | |
| GET | `/agents/{userId}` | — | |
| PUT | `/agents/{userId}` | `UpdateExtensionWorkerRequest{regionId?, activeCases?}` | |
| DELETE | `/agents/{userId}` | — | |

## Roles & permissions — `RolesController` (`/roles`)

| Method | Path | Role | Body |
|---|---|---|---|
| GET | `/roles` | — | — |
| POST | `/roles` | — | `CreateRoleRequest{name, description?}` |
| GET | `/roles/{id}` | — | — |
| GET | `/roles/{id}/permissions` | — | — |
| POST | `/roles/{id}/permissions` | SUPER_ADMIN | `AssignPermissionsRequest{permissionIds[]}` |
| DELETE | `/roles/{id}/permissions/{permissionId}` | SUPER_ADMIN | — |
| GET | `/roles/permissions` | — | — |
| POST | `/roles/permissions` | — | `CreatePermissionRequest{name, description?}` |
| GET | `/roles/modules` | — | — |
| POST | `/roles/modules` | — | `CreateModuleRequest{name, description?}` |

## Tenants — `TenantController` (`/tenants`) and `AdminTenantController` (`/admin-dashboard`)

`TenantController` (no auth guard — basic lookup/creation):

| Method | Path | Body |
|---|---|---|
| GET | `/tenants` | — |
| POST | `/tenants` | `CreateTenantRequest{name, slug, type?}` |
| GET | `/tenants/{id}` | — |

`AdminTenantController` (class-level ADMIN/SUPER_ADMIN, tenant-manage endpoints narrowed further):

| Method | Path | Role override | Body |
|---|---|---|---|
| GET | `/admin-dashboard/settings` | — | — |
| PATCH | `/admin-dashboard/settings` | — | `UpdateTenantSettingsRequest{organizationName?, supportEmail?, minRiskScore?, smsAlertsEnabled?, require2Fa?}` |
| GET | `/admin-dashboard/tenants` | — | — (simple lookup list) |
| GET | `/admin-dashboard/tenants-manage` | SUPER_ADMIN, OWNER | — (paginated: `page`,`limit`,`search?`,`status?`,`type?`) |
| GET | `/admin-dashboard/tenants-manage/{id}` | SUPER_ADMIN, OWNER | — |
| POST | `/admin-dashboard/tenants-manage` | SUPER_ADMIN, OWNER | `CreateTenantManageRequest{name, slug?, type?}` |
| PATCH | `/admin-dashboard/tenants-manage/{id}` | SUPER_ADMIN, OWNER | `UpdateTenantManageRequest{name?, slug?, type?}` |
| PATCH | `/admin-dashboard/tenants-manage/{id}/status` | SUPER_ADMIN, OWNER | `UpdateTenantStatusRequest{status}` |
| DELETE | `/admin-dashboard/tenants-manage/{id}` | SUPER_ADMIN, OWNER | Hard cascading delete (settings → audit logs → users → roles → tenant) |

## Regions / Specialties / Crops (each its own module + controller)

| Method | Path | Role override | Body |
|---|---|---|---|
| GET | `/admin-dashboard/regions` | class-level ADMIN/SUPER_ADMIN | — |
| POST | `/admin-dashboard/regions` | +OWNER | `CreateRegionRequest{name, district?, latitude?, longitude?, areaHectares?, farmersCount?}` |
| PATCH | `/admin-dashboard/regions/{id}` | +OWNER | `UpdateRegionRequest` (all optional) |
| DELETE | `/admin-dashboard/regions/{id}` | +OWNER | — |
| GET | `/admin-dashboard/specialties` | class-level ADMIN/SUPER_ADMIN | — |
| POST | `/admin-dashboard/specialties` | +OWNER | `CreateSpecialtyRequest{name, description?}` |
| PATCH | `/admin-dashboard/specialties/{id}` | +OWNER | `UpdateSpecialtyRequest` |
| DELETE | `/admin-dashboard/specialties/{id}` | +OWNER | — |
| GET | `/admin-dashboard/crops` | ADMIN, SUPER_ADMIN | — (read-only, no mutation endpoints, matching the original Nest scope) |

## Dashboard & reports — `DashboardController` (`/admin-dashboard`, class-level ADMIN/SUPER_ADMIN)

| Method | Path | Role override | Body |
|---|---|---|---|
| GET | `/admin-dashboard/stats` | — | — |
| GET | `/admin-dashboard/active-alerts` | — | — |
| GET | `/admin-dashboard/crop-health` | — | — |
| GET | `/admin-dashboard/interventions` | — | — |
| POST | `/admin-dashboard/interventions` | +OWNER | `CreateInterventionRequest{title, regionId?, extensionWorkerId?, type, status?, scheduledDate?, notes?, outcome?}` |
| GET | `/admin-dashboard/weather-today` | — | — |
| GET | `/admin-dashboard/reports/summary` | +OWNER | — |
| GET | `/admin-dashboard/reports/interventions` | +OWNER | — |
| GET | `/admin-dashboard/reports/extension-workers` | +OWNER | — |
| POST | `/admin-dashboard/reports/export` | +OWNER | `{type?: string}` (defaults `"pdf"`) |

**Widget response shapes** (all wrapped in the standard `{ success, message, data }` envelope):

- `crop-health` → `CropHealthMetrics`:
  ```json
  {
    "overallStatus": "Healthy",
    "ndviScore": 0.71,
    "moistureContentPercent": 64.5,
    "cropHealth": [
      { "region_id": "…uuid…", "region_name": "Adamawa State", "crop": "Maize",
        "stage": "flowering", "ndvi_score": 0.76, "pest_pressure": 18.0,
        "disease_incidence": 10.0, "yield_forecast_pct": 88.0 }
    ]
  }
  ```
  `overallStatus`/`ndviScore`/`moistureContentPercent` are the tenant-wide aggregate; `cropHealth[]`
  is the per-region breakdown (joined from `crop_health` → `regions`/`crops`, scoped to regions where
  the tenant has farmers). The per-region item fields are deliberately **snake_case** (pinned with
  `@get:JsonProperty`) to match the frontend crop-health page + map; the aggregate fields stay
  camelCase like the rest of the API.
- `active-alerts` → **flat** `ActiveAlertItem[]` `{ id, alertType, severity, message, location }` (no wrapper object).
- `weather-today` → `TodayWeatherSummary`:
  ```json
  {
    "temperatureC": 28.6, "condition": "Light Showers", "humidityPercent": 63.0, "rainfallMm": 1.4,
    "weather": [
      { "region_id": "…uuid…", "region_name": "Adamawa State", "temperature_min": 25.6,
        "temperature_max": 31.6, "rainfall_mm": 1.4, "wind_speed_kmh": 11.0, "humidity_pct": 63.0 }
    ]
  }
  ```
  Top-level fields are the aggregate (averaged over `weather[]`); `weather[]` is per-region, fetched
  concurrently from Open-Meteo across all regions (capped at 12). Open-Meteo returns one current
  reading, so `temperature_min/_max` are a ±3 °C diurnal band around it, not a true forecast range.
  Item fields are snake_case (`@get:JsonProperty`) to match NigeriaRiskMap.

### Realtime notifications — `AppNotificationWebSocketHandler`

| Transport | Path | Auth |
|---|---|---|
| WebSocket (native, not Socket.IO) | `wss://<host>/api/v1/notifications` (and `/api/v1/` for presence) | JWT via `?access_token=<jwt>` query param (browsers can't set an `Authorization` header on the WS handshake) |

Server→client message (tenant-filtered from the connecting JWT's `tenantId`; server consumes no
inbound messages):
```json
{ "status": "completed", "jobId": "…", "tenantId": "…", "taskType": "…", "result": { … }, "error": null }
```
`status` is **lowercase** (`queued` / `running` / `completed` / `failed` — from `PredictionStatus.dbValue`);
clients must match case-insensitively.

## Audit logs

| Method | Path | Role | Notes |
|---|---|---|---|
| GET | `/audit-logs` | authenticated | Self-service, scoped to caller's own tenant |
| POST | `/audit-logs` | authenticated | `CreateAuditLogRequest{userId?, action, resource, featureKey?, resourceId?, status?, details?, ipAddress?}` |
| GET | `/admin-dashboard/audit-logs` | ADMIN, SUPER_ADMIN | Admin-wide, paginated + filtered (`page`,`limit`,`userId?`,`action?`,`resource?`) |
| GET | `/admin-dashboard/users/{userId}/activity` | ADMIN, SUPER_ADMIN | `limit` (default 20) |

## ML predictions — `PredictionController` (`/ml`)

| Method | Path | Status | Body |
|---|---|---|---|
| POST | `/ml/coldstart/predict` | 202 Accepted | `ColdstartPredictRequest{latitude, longitude, state?, cropType?, farmSize?}` |
| POST | `/ml/farmers/{farmerId}/predict` | 201 Created | `FarmerPredictRequest{modelName?, modelAlias?}` (optional body) |
| GET | `/ml/predict_status/{jobId}` | 200 | — |
| GET | `/ml/predictions` | 200 | — (tenant's prediction history) |

## Weather — `WeatherController` (`/weather`)

| Method | Path | Query |
|---|---|---|
| GET | `/weather/current` | `lat`, `lon` |
| GET | `/weather/soil` | `lat`, `lon` |

## GIS / Sentinel tiles — `SentinelTileController` (`/gis/sentinel`, class-level ADMIN/SUPER_ADMIN)

| Method | Path | Query | Returns |
|---|---|---|---|
| GET | `/gis/sentinel/tiles/{z}/{x}/{y}.png` | `layer` (`truecolor`\|`ndvi`\|`ndwi`\|`falsecolor`, default `truecolor`), `date` (`YYYY-MM`\|`YYYY-MM-DD`, optional), `access_token` (JWT) | 256×256 `image/png` |

XYZ tile endpoint for the interactive globe — renders Sentinel-2 L2A imagery on demand via the CDSE
Sentinel Hub Process API (`SentinelTileService`). Web-Mercator (EPSG:3857) tiling. The JWT is
accepted as the `access_token` **query param** (Cesium can't set an Authorization header), same as
the notifications WebSocket. Returns a fully-transparent tile when Sentinel Hub is unconfigured, on
error, or where there's no cloud-free scene. `Cache-Control: public, max-age=3600`. See
`SENTINEL_GLOBE_PLAN.md`.

## System health — `SystemHealthController` (`/health`)

| Method | Path | Notes |
|---|---|---|
| GET | `/health` | App-level status (`status`, `uptimeSeconds`, `memoryUsageMb`, `activeThreads`) — distinct from Spring Boot Actuator's own `/actuator/health` |

## WebSocket

`/notifications` — requires a valid JWT to complete the handshake (checked at the exchange level
in `SecurityConfig`, since the connection never reaches a `@PreAuthorize`-guarded controller
method). Broadcasts are filtered to the connecting session's own tenant.

## Actuator (`/actuator/*`)

`health` and `info` are public; every other actuator endpoint (`metrics`, `prometheus`, `env`
where exposed) requires ADMIN or SUPER_ADMIN.
