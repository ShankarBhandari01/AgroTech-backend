# Registration Flow — Role Switch-Case

Source: `modules/auth/usecases/RegisterUserUseCase.kt`, read in full, confirmed current
(2026-07-26). This is the single entry point for user creation — `AuthController.register()`
(`POST /auth/register`) delegates here, and per the file's own doc comment, `FarmerService`'s
farmer-creation path does too, so there is exactly one place role→profile branching happens.

```mermaid
flowchart TD
    Start(["POST /auth/register<br/>RegisterUserRequest&lt;T&gt;"]) --> Resolve["tenantResolver.resolve(tenantIdHeader)"]
    Resolve -->|unknown tenant| ErrTenant["throw IllegalArgumentException<br/>Unknown tenant"]
    Resolve -->|ok| CheckEmail{"email already in use<br/>for this tenant?"}
    CheckEmail -- yes --> ErrEmail["throw IllegalArgumentException<br/>Email already in use"]
    CheckEmail -- no --> CheckPhone{"phone already in use<br/>for this tenant?"}
    CheckPhone -- yes --> ErrPhone["throw IllegalArgumentException<br/>Phone number is already in use"]
    CheckPhone -- no --> CreateUser["INSERT users row<br/>(BCrypt-hashed password, lowercased email)"]
    CreateUser --> AssignRoles["for each role in request.roles<br/>(defaults to [FARMER] if empty)"]
    AssignRoles --> RoleLookup{"role exists in<br/>roles table for tenant?"}
    RoleLookup -- no --> SkipRole["log warning, skip silently<br/>(does not fail the whole registration)"]
    RoleLookup -- yes --> InsertUserRole["INSERT user_roles(userId, roleId)"]
    InsertUserRole --> HasProfile{"request.userProfile<br/>present?"}
    SkipRole --> HasProfile
    HasProfile -- no --> Done(["return created UserEntity"])
    HasProfile -- yes --> Switch{"switch on roleName.uppercase()<br/>for each assigned role"}

    Switch -->|"FARMER"| Farmer["createFarmerProfile(tenantId, userId, profile)"]
    Switch -->|"EXTENSION_WORKER"| ExtWorker["createExtensionWorkerProfile(userId, profile)"]
    Switch -->|"OFFICE_USER"| OfficeUser["createOfficeUserProfile(userId, profile)"]
    Switch -->|"ADMIN / SUPER_ADMIN / GUEST / OWNER<br/>(no case matched)"| NoOp["no profile table — no-op"]

    Farmer --> FarmerConvert["objectMapper.convertValue → CreateFarmerProfileRequest"]
    FarmerConvert --> AutoApprove{"tenant_settings.<br/>auto_approve_farmers?"}
    AutoApprove -- true --> StatusApproved["verificationStatus = APPROVED"]
    AutoApprove -- false --> StatusPending["verificationStatus = PENDING"]
    StatusApproved --> SaveFarmer["INSERT farmer_profiles"]
    StatusPending --> SaveFarmer
    SaveFarmer --> Enqueue["try: predictionService.enqueueFarmerPrediction(tenantId, userId)"]
    Enqueue -->|"exception"| LogErr["catch + log error<br/>(registration still succeeds)"]
    Enqueue -->|"ok"| Done

    ExtWorker --> ExtConvert["objectMapper.convertValue → ExtensionWorkerProfileRequest"]
    ExtConvert --> SaveExt["INSERT extension_worker_profiles<br/>(regionId, activeCases ?: 0)"]
    SaveExt --> SpecialtyLoop["for each id in profile.specialtyIds"]
    SpecialtyLoop --> AssignSpecialty["INSERT extension_worker_specialties(workerId, specialtyId)"]
    AssignSpecialty --> Done

    OfficeUser --> OfficeConvert["objectMapper.convertValue → OfficeUserProfileFields"]
    OfficeConvert --> SaveOffice["INSERT office_user_profiles<br/>(employeeCode, jobTitle, department, designation)"]
    SaveOffice --> Done

    NoOp --> Done

    style ErrTenant fill:#5a1f1f,color:#fff
    style ErrEmail fill:#5a1f1f,color:#fff
    style ErrPhone fill:#5a1f1f,color:#fff
    style LogErr fill:#5a4a1f,color:#fff
```

Whole method runs inside a single `@Transactional` boundary — user row, role assignments, and
profile row all commit or roll back together. The one deliberate exception is the ML prediction
enqueue for farmers, which is wrapped in its own try/catch specifically so a downstream
queue/Redis hiccup can never roll back an otherwise-successful registration.
