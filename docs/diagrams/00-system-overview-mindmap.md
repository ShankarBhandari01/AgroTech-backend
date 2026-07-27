# System Overview Mind Map

High-level map of the whole platform: two repos, one shared Postgres schema, one external ML
service. Built by walking `modules/` (15 modules, 17 controllers) in the Kotlin backend and the
top-level structure of the Next.js frontend.

```mermaid
mindmap
  root((FarmerXential<br/>Agri-SaaS))
    Kotlin Backend
      Spring WebFlux + Coroutines
        Reactive, Netty, R2DBC
        suspend fun throughout
      Auth module
        AuthController /auth
        SessionController /sessions self-service
        AdminSessionController /admin-dashboard admin-wide
        JwtTokenProvider HS256
        SessionService legacy per-userId
        DeviceSessionService new per-sessionId multi-device
      Farmers module
        FarmerController /farmers
        bulk create POST /farmers/all
        verification workflow approve reject
      Extension agents module
        ExtensionWorkerController /agents
        specialty assignment
      Machine learning module
        PredictionController /ml
        PredictionService + Impl
        PredictionQueueConsumer Redis queue
        FastApiMlClient resilience4j wrapped
      Tenant module
        TenantController public-ish /tenants
        AdminTenantController /admin-dashboard settings
      Dashboard module
        DashboardController admin stats
      Regions Crops Specialties Roles modules
        admin-dashboard CRUD each
      Audit module
        AuditLogController self-scoped
        AdminAuditLogController admin-wide
      Weather module
        WeatherController current + soil telemetry
      System health module
        SystemHealthController /health no auth restriction
      Common cross-cutting
        SecurityConfig CSP HSTS CORS
        CorrelationIdWebFilter TraceIdSanitizer
        RoleEnum 7 roles
        MLTaskType enum 7 task types
    Shared PostgreSQL agrotech
      24 tables owned by NestJS migrations
      Flyway layered on top Kotlin additions
      Multi-tenant tenant_id FK pattern
      permissions + role_permissions tables
        exist in DB, NOT yet enforced in code
    Redis via Redisson
      Session blobs user_session:sessionId
      Refresh token rotation with grace period
      Prediction job queue
      Rate limiting
    External FastAPI ML service
      predict/farmer
      predict/coldstart
      predict/crop-health
      health
      resilience4j circuit breaker retry bulkhead
    Next.js Frontend agri-ews
      Route Handlers as thin proxy
        /api/proxy/*path catch-all
        /api/auth/* login refresh logout
      Per-tab session isolation
        sessionStorage-sourced bearer token client side
        Server Components fall back to shared httpOnly cookie known limitation
      HttpClient + interceptor chain
        RetryInterceptor with backend-down cooldown
        auth-interceptor 401 refresh-and-retry
      Dashboard sections
        Server Component data fetch via getServerDashboardApi
```
