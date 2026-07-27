# Class Diagrams — Backend Modules

Source: read directly from current `.kt` files under `src/main/kotlin/com/farmerxential/agri/modules/`
(2026-07-26). Every module follows the same layering convention established by this session's
interface-extraction pass: **Controller → Service (interface) ← ServiceImpl → Repository**.
Controllers depend on the interface, never the `Impl` class directly — Spring autowires the single
implementation automatically.

Split into several diagrams rather than one — 13 modules in a single `classDiagram` would be
unreadable. Grouped by how the modules actually relate to each other, not alphabetically.

## Auth & Tenancy

```mermaid
classDiagram
    class AuthController {
        +getMe(jwt) CurrentUserResponse
        +login(request) LoginResponse
        +refresh(exchange) RefreshTokenResponse
        +register(request) UserEntity
        +logout(exchange)
        +getSessions(jwt) List~DeviceSessionInfo~
        +revokeOneSession(jwt, id)
        +revokeAllOtherSessions(jwt)
    }
    class SessionController {
        +getSession(jwt, auth, userId)
        +revokeSession(jwt, auth, userId)
    }
    class AdminSessionController {
        +getActiveSessions()
        +getOnlineUsers()
    }
    class AdminTenantController {
        +getSettings(tenantId)
        +updateSettings(tenantId, request)
        +getTenants()
        +getTenantsManage(page, limit, search, status, type)
        +createTenantManage(request)
        +updateTenantManage(id, request)
        +updateTenantManageStatus(id, request)
        +deleteTenantManage(id)
    }
    class TenantController {
        +getAllTenants() Flow~TenantEntity~
        +createTenant(request) TenantEntity
        +getTenantById(id) TenantEntity
    }

    class AuthService {
        <<interface>>
        +login(request, tenantId) LoginResponse
        +refreshToken(sessionId, presented) RefreshTokenResponse
    }
    class AuthServiceImpl
    class SessionService {
        <<interface>>
    }
    class SessionServiceImpl
    class DeviceSessionService {
        <<interface>>
        +createSession(...)
        +getUserSessions(userId, currentSessionId)
        +revokeSessionForUser(userId, sessionId)
        +revokeAllOtherSessions(userId, currentSessionId)
        +validateAndRotateRefreshToken(sessionId, presented)
    }
    class DeviceSessionServiceImpl
    class TenantService { <<interface>> }
    class TenantServiceImpl
    class TenantSettingsService { <<interface>> }
    class TenantSettingsServiceImpl
    class TenantManagementService { <<interface>> }
    class TenantManagementServiceImpl

    class UserR2dbcRepository
    class UserSessionR2dbcRepository
    class TenantR2dbcRepository
    class TenantSettingsR2dbcRepository
    class RoleR2dbcRepository

    AuthController --> AuthService
    AuthController --> DeviceSessionService
    SessionController --> SessionService
    AdminSessionController --> SessionService
    AdminTenantController --> TenantService
    AdminTenantController --> TenantSettingsService
    AdminTenantController --> TenantManagementService
    TenantController --> TenantService

    AuthServiceImpl ..|> AuthService
    SessionServiceImpl ..|> SessionService
    DeviceSessionServiceImpl ..|> DeviceSessionService
    TenantServiceImpl ..|> TenantService
    TenantSettingsServiceImpl ..|> TenantSettingsService
    TenantManagementServiceImpl ..|> TenantManagementService

    AuthServiceImpl --> UserR2dbcRepository
    AuthServiceImpl --> RoleR2dbcRepository
    DeviceSessionServiceImpl --> UserSessionR2dbcRepository
    TenantServiceImpl --> TenantR2dbcRepository
    TenantSettingsServiceImpl --> TenantSettingsR2dbcRepository
    TenantManagementServiceImpl --> TenantR2dbcRepository
```

**Note on the two session abstractions**: `SessionService` (userId-keyed, one slot per user) is
kept alive only to back the legacy admin-wide `/admin-dashboard/sessions` view.
`DeviceSessionService` (sessionId-keyed, many slots per user) is the real multi-device model and
backs everything self-service. See `03-flow-auth.md` for why both exist rather than one replacing
the other outright.

## Farmers, Extension Workers, ML Predictions

```mermaid
classDiagram
    class FarmerController {
        +getRankedFarmers(tenantId, page, limit)
        +createFarmer(tenantId, request) FarmerProfileEntity
        +createFarmers(tenantId, requests) List~FarmerProfileEntity~
        +getFarmerByUserId(userId) FarmerProfileEntity
        +updateFarmer(userId, request)
        +deleteFarmer(userId)
        +updateStatus(farmerId, request)
    }
    class ExtensionWorkerController {
        +getAllWorkers() Flow~ExtensionWorkerProfileEntity~
        +createAgent(tenantId, request) ExtensionWorkerProfileEntity
        +getWorkerByUserId(userId)
        +updateWorker(userId, request)
        +deleteWorker(userId)
    }
    class PredictionController {
        +predictColdstart(tenantId, request) ColdstartPredictResponse
        +predictFarmer(tenantId, farmerId, request) PredictionJobResponse
        +getCropHealth(tenantId) PredictionJobResponse
        +getPredictionStatus(jobId) PredictionStatusResponse
        +getPredictions(tenantId) Flow~FarmerPredictionEntity~
    }

    class FarmerService { <<interface>> }
    class FarmerServiceImpl
    class ExtensionWorkerService { <<interface>> }
    class ExtensionWorkerServiceImpl
    class PredictionService { <<interface>> }
    class PredictionServiceImpl
    class RegisterUserUseCase {
        +execute(request, tenantId) UserEntity
    }
    class PredictionQueueConsumer {
        -callMlService(job) PythonMlResponse
    }
    class FastApiMlClient {
        +predictFarmer(payload)
        +predictColdstart(payload)
        +getCropHealth()
    }
    class RedissonQueueService

    FarmerController --> FarmerService
    ExtensionWorkerController --> ExtensionWorkerService
    PredictionController --> PredictionService
    FarmerServiceImpl --> RegisterUserUseCase : createFarmer/createFarmers
    ExtensionWorkerServiceImpl --> RegisterUserUseCase : createAgent
    RegisterUserUseCase --> PredictionService : auto-enqueue on farmer create
    PredictionServiceImpl --> RedissonQueueService : enqueue job
    PredictionQueueConsumer --> RedissonQueueService : poll job
    PredictionQueueConsumer --> FastApiMlClient : call ML service
    FarmerServiceImpl ..|> FarmerService
    ExtensionWorkerServiceImpl ..|> ExtensionWorkerService
    PredictionServiceImpl ..|> PredictionService
```

## Roles, Permissions, Reference Data (Regions/Specialties/Crops)

```mermaid
classDiagram
    class RolesController {
        +createRole(request)
        +assignPermissions(id, request)  ADMIN-only, hasRole('SUPER_ADMIN')
        +createPermission(request)
        +createModule(tenantId, request)
    }
    class PermissionChecker {
        <<Component "permissionChecker">>
        +hasAny(authentication, required...) Mono~Boolean~
        -checkPermission(userId, required) Boolean
    }
    class RegionsController {
        +getRegions()
        +createRegion(request)  ADMIN/SUPER_ADMIN/OWNER
        +updateRegion(id, request)
        +deleteRegion(id)
    }
    class SpecialtiesController
    class CropsController {
        +getCrops()  read-only, no mutation endpoints — matches Nest exactly
    }

    class RolesService { <<interface>> }
    class RolesServiceImpl
    class RegionService { <<interface>> }
    class RegionServiceImpl
    class SpecialtyService { <<interface>> }
    class SpecialtyServiceImpl

    RolesController --> RolesService
    RegionsController --> RegionService
    SpecialtiesController --> SpecialtyService
    CropsController --> CropR2dbcRepository : direct — trivial passthrough,\nno service layer needed

    PermissionChecker --> UserR2dbcRepository : getCurrentUserProfile()\n(reuses GET /auth/me's data source)
    RolesServiceImpl ..|> RolesService
    RegionServiceImpl ..|> RegionService
    SpecialtyServiceImpl ..|> SpecialtyService

    note for PermissionChecker "Every @PreAuthorize permission check across\nUsersController and ExtensionWorkerController\ncalls this bean via SpEL: @permissionChecker.hasAny(...)"
```

## Dashboard, Reports, Audit (post god-class split)

```mermaid
classDiagram
    class DashboardController {
        +getStats(tenantId)
        +getActiveAlerts(tenantId)
        +getCropHealth(tenantId)
        +getInterventions(tenantId)
        +createIntervention(tenantId, request)
        +getWeatherToday(tenantId)
        +getReportSummary(tenantId)
        +getInterventionsReport(tenantId)
        +getExtensionWorkersReport(tenantId)
        +exportReport(tenantId, body)
    }
    class AdminAuditLogController {
        +getAuditLogs(page, limit, filters)
        +getUserActivity(userId, limit)
    }
    class AuditLogController {
        +getLogs(tenantId)  self-service, tenant-scoped
        +recordLog(tenantId, request)
    }

    class DashboardService { <<interface>> }
    class DashboardServiceImpl
    class AuditLogService { <<interface>> }
    class AuditLogServiceImpl
    class AdminDashboardStatsUseCase
    class AdminDashboardActiveAlertsUseCase
    class AdminDashboardCropHealthUseCase
    class AdminDashboardInterventionsUseCase
    class AdminDashboardWeatherTodayUseCase
    class AdminDashboardReportSummaryUseCase
    class AdminDashboardExtensionWorkersReportUseCase
    class AdminDashboardReportExportUseCase

    DashboardController --> DashboardService : createIntervention only
    DashboardController --> AdminDashboardStatsUseCase
    DashboardController --> AdminDashboardActiveAlertsUseCase
    DashboardController --> AdminDashboardCropHealthUseCase
    DashboardController --> AdminDashboardInterventionsUseCase
    DashboardController --> AdminDashboardWeatherTodayUseCase
    DashboardController --> AdminDashboardReportSummaryUseCase
    DashboardController --> AdminDashboardExtensionWorkersReportUseCase
    DashboardController --> AdminDashboardReportExportUseCase
    AdminAuditLogController --> AuditLogService
    AuditLogController --> AuditLogService
    DashboardServiceImpl ..|> DashboardService
    AuditLogServiceImpl ..|> AuditLogService

    note for DashboardController "Trimmed down from a god-class this session.\nSettings/tenant-manage moved to AdminTenantController,\nregions/specialties/crops moved to their own modules,\naudit-logs/user-activity moved to AdminAuditLogController.\nThis controller now owns ONLY dashboard widgets + reports."
```
