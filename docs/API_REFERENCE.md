# API Reference

All paths below are relative to the WebFlux base path **`/api/v1`** (e.g. `POST /auth/login` is
actually `POST /api/v1/auth/login`). Every response is wrapped as `ApiResponse<T>`:
`{ "success": boolean, "message": string, "data": T | null }`.

Authentication: a JWT is accepted either as `Authorization: Bearer <token>` or via the
`accessToken` httpOnly cookie. Tenant-scoped endpoints additionally require an `X-Tenant: <slug>`
header. Role requirements below refer to `@PreAuthorize` checks; endpoints with no role listed
are open to any authenticated caller (or public, as noted).

## Table of Contents (by feature / module)

| Module | What it covers | Section |
|---|---|---|
| **Auth & session** | Login/refresh/logout, current user, per-device self-service sessions | [Auth](#auth--authcontroller-auth) · [Device sessions](#device-sessions-self-service--authcontroller-authsessions) · [Admin sessions](#admin-sessions--adminsessioncontroller-admin-dashboard) |
| **Users** | Admin user directory (with roles), farmer verification review | [Users](#users--userscontroller-admin-dashboard-class-level-adminsuper_adminowner) |
| **Registration drafts** | Save and resume an unfinished farmer registration | [Registration drafts](#registration-drafts--registrationdraftcontroller-admin-dashboardregistration-drafts) |
| **Farmers** | Farmer profile CRUD, ranked/admin farmer list | [Farmers](#farmers--farmercontroller-farmers) |
| **Alerts** | Early-warning alert CRUD | [Alerts](#alerts--alertscontroller-alerts) |
| **Extension workers** | Field-agent CRUD | [Extension workers](#extension-workers--extensionworkercontroller-agents) |
| **RBAC** | Roles, permissions, modules (roles carry their assigned permissions) | [Roles & permissions](#roles--permissions--rolescontroller-admin-dashboard) |
| **Tenancy & settings** | Tenant lookup/management, tenant settings | [Tenants & settings](#tenants--tenantcontroller-tenants-and-admintenantcontroller-admin-dashboard) |
| **Reference data** | Regions, specialties, crops | [Regions / Specialties / Crops](#regions--specialties--crops-each-its-own-module--controller) |
| **Dashboard** | Stats, crop-health, weather, interventions, reports | [Dashboard & reports](#dashboard--reports--dashboardcontroller-admin-dashboard-class-level-adminsuper_admin) |
| **Realtime** | Prediction status push over WebSocket | [Realtime notifications](#realtime-notifications--appnotificationwebsockethandler) |
| **Audit** | Activity/audit logs | [Audit logs](#audit-logs) |
| **ML** | Coldstart & farmer risk prediction jobs | [ML predictions](#ml-predictions--predictioncontroller-ml) |
| **Weather / GIS** | Weather & soil lookups, Sentinel-2 tiles | [Weather](#weather--weathercontroller-weather) · [GIS / Sentinel tiles](#gis--sentinel-tiles--sentineltilecontroller-gissentinel-class-level-adminsuper_admin) |
| **Ops** | Health, actuator | [System health](#system-health--systemhealthcontroller-health) · [Actuator](#actuator-actuator) |

## Auth — `AuthController` (`/auth`)

| Method | Path | Auth | Body | Notes |
|---|---|---|---|---|
| GET | `/auth/me` | authenticated | — | Full current-user profile: tenant, roles+permissions, extension-worker/farmer/office profile — backed by a single `get_current_user_profile` Postgres function |
| POST | `/auth/login` | public | `LoginRequest{email, password, remember?}` | Returns `{token, refreshToken}` only (deliberately minimal) |
| POST | `/auth/refresh` | public | reads `refreshToken` cookie | Returns rotated `{token, refreshToken}` |
| POST | `/auth/register` | public | `RegisterUserRequest<T>{firstName, lastName, email, phone, address?, password, roles[], userProfile?}` | `userProfile` shape depends on `roles` (farmer profile, extension-worker profile, etc.) — resolved by a role-based switch-case in `RegisterUserUseCase` |
| POST | `/auth/logout` | any | — | Clears access/refresh cookies, revokes the session |

## Device sessions (self-service) — `AuthController` (`/auth/sessions`)

Multi-device session management, backed by the single `DeviceSessionService` store (per-`sessionId`
Redis blob + durable Postgres backup). The legacy per-userId `SessionService` and its
`/sessions/{userId}` controller were removed — this is the one source of truth for sessions.

| Method | Path | Auth | Notes |
|---|---|---|---|
| GET | `/auth/sessions` | authenticated | Caller's own device sessions — `List<DeviceSessionInfo>{sessionId, userId, tenantId, userAgent, ipAddress, lastActiveAt, isCurrent}` |
| DELETE | `/auth/sessions/{id}` | authenticated | Revoke one of the caller's sessions by `sessionId` |
| DELETE | `/auth/sessions` | authenticated | Revoke all of the caller's OTHER sessions (keeps the current one) |

## Admin sessions — `AdminSessionController` (`/admin-dashboard`)

| Method | Path | Role | Notes |
|---|---|---|---|
| GET | `/admin-dashboard/sessions` | ADMIN, SUPER_ADMIN | Every active device session across the system — `List<DeviceSessionInfo>` (same shape as above) |
| DELETE | `/admin-dashboard/sessions/{userId}` | ADMIN, SUPER_ADMIN | Force-revoke **all** of that user's device sessions |
| GET | `/admin-dashboard/online` | ADMIN, SUPER_ADMIN | List of currently-online user IDs |

## Users — `UsersController` (`/admin-dashboard`, class-level ADMIN/SUPER_ADMIN/OWNER)

| Method | Path | Role override | Body | Notes |
|---|---|---|---|---|
| GET | `/admin-dashboard/users` | — | — | Paginated (`page`,`limit`,`status?`,`search?`). Rows are `AdminUserResponse` — the user **plus `roles: [{name}]`** (batched, no N+1) so the directory's Roles column populates |
| GET | `/admin-dashboard/users/{id}` | — | — | |
| POST | `/admin-dashboard/users` | — | `RegisterUserRequest<*>` | Optional `?draftId=<uuid>` submits a saved registration draft, deleted in the same transaction — a second submit of the same draft is `409`. Optional `Idempotency-Key` header (send a fresh one per attempt): a retry returns the user the first attempt created rather than creating a second. Same key with a different body is `409`, as is a retry while the first attempt is still running |
| PATCH | `/admin-dashboard/users/{id}` | — | `UpdateUserRequest{firstName?, lastName?, phone?, address?}` | |
| PATCH | `/admin-dashboard/users/{id}/status` | — | `UpdateUserStatusRequest{status}` | |
| DELETE | `/admin-dashboard/users/{id}` | — | — | |
| GET | `/admin-dashboard/farmers/ranked` | ADMIN, SUPER_ADMIN, EXTENSION_WORKER, OFFICE_USER, OWNER | — | Paginated, filters: `lga?`,`status?`,`isHighRisk?`. Rows are `RankedFarmerResponse` — a **single `farmer_profiles ⨝ users` query** so each row carries the farmer's identity (`id`=userId, `firstName`,`lastName`,`email`,`phone`,`address`) alongside the profile fields (no more "Unknown / N/A") |
| PATCH | `/admin-dashboard/farmers/{id}/review` | — | `UpdateFarmerStatusRequest{status, reason?}` | Approve/reject a farmer's verification |

## Registration drafts — `RegistrationDraftController` (`/admin-dashboard/registration-drafts`)

An in-progress farmer registration, saved so it can be resumed. Every endpoint is gated on
`farmers:create` (if you may create a farmer you may draft one) and scoped to the caller: RLS scopes
rows to the tenant, and a `created_by` predicate scopes them to the person. A colleague's draft
returns `404`, not `403` — it should not be confirmed to exist.

`payload` is the form's own JSON, stored verbatim and never interpreted by the server (the sole
exception: `profilePicture` and `userProfile.farms[].farmPhoto` are read out so those uploads outlive
the 24-hour staging sweep for as long as the draft holds them). Nothing is validated until submit.

| Method | Path | Body | Notes |
|---|---|---|---|
| POST | `/admin-dashboard/registration-drafts` | `{payload, currentStep?}` | Starts a draft. Returns `{id, payload, currentStep, version, updatedAt, expiresAt}` |
| PUT | `/admin-dashboard/registration-drafts/{id}` | `{payload, currentStep, version}` | Autosave. `version` is the one the client holds; a stale one is **`409`, never applied** — the response says which version the server has so the client can offer it. Payload cap 256 KB (`413`) |
| GET | `/admin-dashboard/registration-drafts` | — | The caller's own drafts, most recently edited first. No payloads — `{id, label, currentStep, updatedAt, expiresAt}`. `label` is derived per request: name → phone → "Untitled draft" |
| GET | `/admin-dashboard/registration-drafts/{id}` | — | Full payload, for rehydrating the form at `currentStep` |
| DELETE | `/admin-dashboard/registration-drafts/{id}` | — | Discard |

Drafts expire 30 days after their last edit, rolled forward on every save; the photos they hold are
swept once the draft goes. Submit with `POST /admin-dashboard/users?draftId=…`.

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

### `userProfile.farms[]` — production units

Each element is one production unit. `productionType` decides which capture object it carries; omit
it and the unit is a `CROP` plot.

> **Breaking change.** The `crops[]` array of names is **gone**. A crop plot now sends `cropIds[]` —
> ids from `GET /admin-dashboard/crops` — and fish/livestock send a typed `fish` or `livestock`
> object. Existing rows were migrated by `V47__production_units.sql`, which matched each stored crop
> name to the reference table and added any it had not seen.
>
> Ids rather than names because a name cannot be joined to `crop_health`, which keys on `crops.id` —
> so "crop-health risk for the crops this farmer grows" was previously unanswerable. Ids also stop a
> typo becoming a permanent new crop.
>
> `V48__seed_crops.sql` seeds the reference table with the thirteen crops the product has been
> offering, so `GET /admin-dashboard/crops` is populated on every environment. `agri-ews` has been
> updated to fetch that list rather than hardcode it.

| `productionType` | Carries | Required? |
|---|---|---|
| `CROP` (default) | `cropIds[]` — crop ids | Optional; a plot whose crops are not yet captured may send none |
| `FISH` | `fish{...}` | Required |
| `LIVESTOCK` | `livestock{...}` | Required |

A unit carrying the wrong type's object is a `400` — a `CROP` unit with `fish` would otherwise write
nothing and look like a successful registration of an empty plot.

```jsonc
{ "productionType": "CROP", "cropIds": ["9f1c…", "3a7b…"], "farmSize": "2 ha" }

{ "productionType": "FISH",
  "fish": { "cultureSystem": "EARTHEN_POND", "unitCount": 2, "unitSize": "20x10m",
            "species": ["CATFISH", "TILAPIA"], "speciesOther": null, "stockingQuantity": 4000,
            "productionStage": "GROW_OUT", "waterSource": "BOREHOLE",
            "feedType": "COMMERCIAL_FLOATING", "feedAffordability": "STRUGGLING" } }

{ "productionType": "LIVESTOCK",
  "livestock": { "animals": [ { "type": "GOATS", "count": 12, "purpose": "MEAT",
                                "feedType": "grazing", "feedAffordability": "CANNOT" } ],
                 "housingSystem": "SEMI_INTENSIVE", "waterAccess": "UNRELIABLE",
                 "veterinaryAccess": "NONE",
                 "recentLosses": { "count": 5, "cause": "DISEASE" } } }
```

`feedAffordability` is **required** on every fish unit and every animal entry — feed is the
framework's strongest early distress signal, so it is not an optional extra. It is `NOT NULL` in the
database too, not just in the request model.

Accepted values: `cultureSystem` `EARTHEN_POND|CONCRETE_TANK|TARPAULIN_TANK|CAGE_OR_PEN` ·
`species` `CATFISH|TILAPIA|HETEROCLARIAS|OTHER` · `productionStage`
`FINGERLING|JUVENILE|GROW_OUT|READY_FOR_HARVEST` · `waterSource`
`BOREHOLE|WELL|RIVER_CREEK|RAIN_FED|OTHER` · `fish.feedType`
`COMMERCIAL_FLOATING|COMMERCIAL_SINKING|LOCALLY_FORMULATED|FARM_MADE` · `animals[].type`
`POULTRY|GOATS|PIGS|CATTLE|RABBITS` · `purpose` `MEAT|EGGS|BREEDING|DAIRY|MIXED` · `housingSystem`
`FREE_RANGE|SEMI_INTENSIVE|INTENSIVE` · `waterAccess` `RELIABLE|UNRELIABLE` · `veterinaryAccess`
`VET_AND_VACCINES|VACCINES_ONLY|NONE` · `recentLosses.cause` `DISEASE|FLOOD|THEFT|UNKNOWN` ·
`feedAffordability` `AFFORD|STRUGGLING|CANNOT`. `animals[].feedType` is free text — the framework
lists examples per animal rather than a closed set.

Every one of those is a `CHECK` constraint in the database as well as an enum in the request model,
so an out-of-vocabulary value is refused whoever writes it. An unknown `cropIds` entry is a `400`
naming the id, not a foreign-key error.

Responses return the same three fields: `cropIds` as an array of ids, `fish`/`livestock` as objects
(null when the unit is not that type).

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

## Roles & permissions — `RolesController` (`/admin-dashboard`)

All list GETs return the standard `ApiResponse<List<…>>` envelope (consistent with every other
endpoint — they previously returned bare JSON arrays).

| Method | Path | Role | Body |
|---|---|---|---|
| GET | `/admin-dashboard/roles` | — | — — returns `List<AdminRoleResponse>`: each role **with its `rolePermissions: [{permissionId, permissionName}]`** so the permission matrix shows what's assigned |
| POST | `/admin-dashboard/roles` | — | `CreateRoleRequest{name, description?}` |
| GET | `/admin-dashboard/roles/{id}` | — | — |
| GET | `/admin-dashboard/roles/{id}/permissions` | — | — |
| POST | `/admin-dashboard/roles/{id}/permissions` | SUPER_ADMIN | `AssignPermissionsRequest{permissionIds[]}` — **idempotent** (`INSERT … ON CONFLICT DO NOTHING`); re-assigning an existing permission is a no-op, not a 500. Accepts an optional `Idempotency-Key` header. |
| DELETE | `/admin-dashboard/roles/{id}/permissions/{permissionId}` | SUPER_ADMIN | — |
| GET | `/admin-dashboard/permissions` | — | — |
| POST | `/admin-dashboard/permissions` | — | `CreatePermissionRequest{name, description?}` |
| GET | `/admin-dashboard/modules` | — | — |
| POST | `/admin-dashboard/modules` | — | `CreateModuleRequest{name, description?}` |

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
| PATCH | `/admin-dashboard/settings` | — | `UpdateTenantSettingsRequest` — partial update covering the **full** settings surface: `organizationName?, supportEmail?, timezone?, minRiskScore?, ndviDroughtThreshold?, rainfallDeficitThreshold?, pestPressureAlertLevel?, autoEscalateAfterHrs?, smsAlertsEnabled?, emailDigestEnabled?, criticalPushEnabled?, weeklyReportEnabled?, ccAlertEmails?, require2Fa?, sessionTimeoutMins?, auditLoggingEnabled?, primarySatelliteProvider?, icpacWeatherApiEnabled?, iotSensorNetworkEnabled?, koboCollectWebhookEnabled?, autoApproveFarmers?, highRiskThreshold?` (previously only 5 fields were accepted; the rest were silently dropped) |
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
| GET | `/admin-dashboard/crops` | `crops:read` | The reference list every farm's crops are keyed on |
| POST | `/admin-dashboard/crops` | `crops:manage` | `{name}`. **Idempotent by name** (trimmed, case-insensitive): adding one that exists returns it rather than creating a duplicate |
| PATCH | `/admin-dashboard/crops/{id}` | `crops:manage` | `{name}`. Renaming re-labels every farm that references it — farms store the id, so no data moves. `409` if another crop already has that name |
| DELETE | `/admin-dashboard/crops/{id}` | `crops:manage` | `409` with a count if any `farm_crops` or `crop_health` row uses it. Not cascaded: those rows are field-collected and measured data |

> **The crops list is global.** `crops` has no `tenant_id`, so a crop added here appears in every
> tenant's registration picker and one removed disappears from all of them — the same as
> `specialties` and `regions`. The mutations are gated to managers for that reason.

## Animal types — `AnimalTypesController` (`/admin-dashboard/animal-types`)

The catalogue a livestock holding records its herds against. **Global, like crops** — no `tenant_id`.
Gated on the crops permissions: same kind of object, same curator.

| Method | Path | Auth | Notes |
|---|---|---|---|
| GET | `/admin-dashboard/animal-types` | `crops:read` | `{id, name, tluFactor}` |
| POST | `/admin-dashboard/animal-types` | `crops:manage` | `{name, tluFactor}`. **The factor is required, not defaulted.** Idempotent by name when the factor matches; a `409` when the name exists with a *different* factor, because silently returning the old row would look like the new weight had been applied |
| PATCH | `/admin-dashboard/animal-types/{id}` | `crops:manage` | `{name?, tluFactor?}`. Re-weighting is the expected edit — see below |
| DELETE | `/admin-dashboard/animal-types/{id}` | `crops:manage` | `409` with a count if any herd is recorded against it |

> **What `tluFactor` is.** A vulnerability score cannot add 40 chickens to 3 cattle, so a mixed herd
> is converted to **Tropical Livestock Units** — 1 TLU being a 250 kg animal. Hence cattle `0.7`,
> pigs `0.2`, goats `0.1`, rabbits `0.02`, poultry `0.01`. It lives on the row rather than in code so
> that adding a type forces stating its weight: a type without one would contribute **zero** to a
> farmer's livestock units, and 200 ducks would score as no livestock at all.
>
> The seeded five are FAO/ILRI figures (rabbits interpolated) and are a starting point for the Niger
> Delta, not settled truth — a local scavenging bird is smaller than the reference animal `0.01` came
> from. Being data rather than a constant is what makes tuning them not a release.

## Production units — `ProductionUnitController` (`/admin-dashboard/production-units`)

The admin view of every crop plot, fish pond and livestock holding in the tenant. Gated on the
existing farmers permissions: a farm is a farmer's, and whoever may edit the farmer may edit what
they produce.

| Method | Path | Auth | Notes |
|---|---|---|---|
| GET | `/admin-dashboard/production-units` | `farmers:read` | `type?`,`state?`,`lga?`,`search?`,`page`,`limit`. Rows carry the farmer's name and a one-line `summary` of what the unit holds (crop names · `"2 unit(s) · CATFISH"` · `"12 goats"`), aggregated server-side to avoid an N+1 over four child tables |
| GET | `/admin-dashboard/production-units/{id}` | `farmers:read` | One unit with its `cropIds` / `fish` / `livestock` |
| PATCH | `/admin-dashboard/production-units/{id}` | `farmers:update` | Body is a `FarmRequest`. Validated by the same service registration uses, so the two paths cannot drift. The id in the URL wins over any id in the body |
| DELETE | `/admin-dashboard/production-units/{id}` | `farmers:delete` | Cascades into `farm_crops`, `fish_units`, `fish_unit_species`, `livestock_holdings`, `livestock_animals` |

**There is no create, and no fish- or livestock-specific route.** `farms.farmer_profile_id` is
`NOT NULL`, so a unit without a farmer is not a state the schema can hold — new ones are added by
registering or editing their farmer. Fish and livestock are keyed by `farm_id` and are edited through
the unit that locates them. A unit belonging to another tenant is `404`, not `403`.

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
| WebSocket (native, not Socket.IO) | `wss://<host>/api/v1/notifications` (and `/api/v1/` for presence) | JWT via the **`Sec-WebSocket-Protocol`** header — the browser connects with `new WebSocket(url, ["access_token", <jwt>])`, keeping the token out of the URL (query params leak into logs/history). A legacy `?access_token=<jwt>` query param is still accepted for backward compatibility. |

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
`docs/plans/SENTINEL_GLOBE_PLAN.md`.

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
