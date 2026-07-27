# Entity-Relationship Diagram

Source of truth: the **live `agrotech` PostgreSQL database**, introspected directly via
`information_schema` (`\dt`, `table_constraints`, `key_column_usage`,
`constraint_column_usage`, `columns`) — not inferred from Kotlin `@Table` entity classes, which are
known to lag the schema (e.g. `user_sessions` predates its own Kotlin entity by one revision
earlier this session). 23 domain tables, 28 foreign keys, all confirmed on
2026-07-25/26.

> **Note on `permissions` / `role_permissions`**: both tables are now fully read and enforced.
> `get_current_user_profile()` (V4) joins `role_permissions`/`permissions` to build each role's
> permission list, and `PermissionChecker` (`common/security/PermissionChecker.kt`) uses that data
> in `@PreAuthorize` checks across `UsersController`/`ExtensionWorkerController`. See
> [06-use-case-diagram.md](./06-use-case-diagram.md) for the full enforcement matrix. (An earlier
> pass of this note said "no application code reads them" — that was true before the
> permission-enforcement work landed and is now stale; corrected here.)

```mermaid
erDiagram
    TENANTS ||--o{ USERS : "has"
    TENANTS ||--o{ ROLES : "scopes"
    TENANTS ||--o{ TENANT_SETTINGS : "configures"
    TENANTS ||--o{ MODULES : "enables"
    TENANTS ||--o{ INTERVENTIONS : "scopes"
    TENANTS ||--o{ USER_ACTIVITY_LOGS : "scopes"
    TENANTS ||--o{ USER_SESSIONS : "scopes"
    TENANTS ||--o{ FARMER_PROFILES : "scopes"
    TENANTS ||--o{ EXTENSION_WORKER_PROFILES : "scopes"
    TENANTS ||--o{ OFFICE_USER_PROFILES : "scopes"
    TENANTS ||--o{ FARMER_PREDICTIONS : "scopes"

    USERS ||--o| FARMER_PROFILES : "1:1 profile"
    USERS ||--o| EXTENSION_WORKER_PROFILES : "1:1 profile"
    USERS ||--o| OFFICE_USER_PROFILES : "1:1 profile"
    USERS ||--o{ USER_ROLES : "assigned"
    ROLES ||--o{ USER_ROLES : "assigned to"
    USERS ||--o{ USER_ACTIVITY_LOGS : "performs"
    USERS ||--o{ USER_SESSIONS : "owns"
    USERS ||--o{ INTERVENTIONS : "as extension worker"

    ROLES ||--o{ ROLE_PERMISSIONS : "grants"
    PERMISSIONS ||--o{ ROLE_PERMISSIONS : "granted via"

    REGIONS ||--o{ FARMER_PROFILES : "located in"
    REGIONS ||--o{ EXTENSION_WORKER_PROFILES : "assigned to"
    REGIONS ||--o{ INTERVENTIONS : "targets"
    REGIONS ||--o{ CROP_HEALTH : "measured in"

    CROPS ||--o{ CROP_HEALTH : "measured for"
    CROPS ||--o{ FARMERS_CROPS : "grown by"
    FARMER_PROFILES ||--o{ FARMERS_CROPS : "grows"

    FARMER_PROFILES ||--o{ FARMER_PREDICTIONS : "predicted for"
    FARMER_PROFILES ||--o| FARMERS_ML_PROFILES : "1:1 ML features"

    EXTENSION_WORKER_PROFILES ||--o{ EXTENSION_WORKER_SPECIALTIES : "has"
    SPECIALTIES ||--o{ EXTENSION_WORKER_SPECIALTIES : "assigned via"

    TENANTS {
        uuid id PK
        varchar name
        varchar slug
        enum status
        enum type
        timestamp created_at
        timestamp updated_at
    }

    USERS {
        uuid id PK
        uuid tenant_id FK
        varchar first_name
        varchar last_name
        varchar email
        varchar phone
        varchar address
        varchar password_hash
        varchar status
        uuid created_by
        timestamp created_at
        timestamp updated_at
    }

    ROLES {
        uuid id PK
        uuid tenant_id FK
        varchar name
        varchar description
        timestamp created_at
    }

    USER_ROLES {
        uuid user_id PK,FK
        uuid role_id PK,FK
        timestamp created_at
    }

    PERMISSIONS {
        uuid id PK
        varchar name
        varchar description
        timestamp created_at
    }

    ROLE_PERMISSIONS {
        uuid role_id PK,FK
        uuid permission_id PK,FK
    }

    TENANT_SETTINGS {
        uuid id PK
        uuid tenant_id FK
        text organization_name
        text support_email
        text timezone
        int min_risk_score
        real ndvi_drought_threshold
        real rainfall_deficit_threshold
        real pest_pressure_alert_level
        int auto_escalate_after_hrs
        bool sms_alerts_enabled
        bool email_digest_enabled
        bool critical_push_enabled
        bool weekly_report_enabled
        text cc_alert_emails
        bool require_2fa
        int session_timeout_mins
        bool audit_logging_enabled
        text primary_satellite_provider
        bool icpac_weather_api_enabled
        bool iot_sensor_network_enabled
        bool kobo_collect_webhook_enabled
        bool auto_approve_farmers
        int high_risk_threshold
        timestamp created_at
        timestamp updated_at
    }

    MODULES {
        uuid id PK
        varchar name
        varchar description
        uuid tenant_id FK
        timestamp created_at
        timestamp updated_at
    }

    USER_ACTIVITY_LOGS {
        uuid id PK
        uuid user_id FK
        uuid tenant_id FK
        varchar action
        varchar resource
        varchar feature_key
        varchar resource_id
        jsonb details
        varchar status
        varchar ip_address
        varchar user_agent
        timestamptz created_at
    }

    USER_SESSIONS {
        uuid id PK
        uuid user_id FK
        uuid tenant_id FK
        varchar refresh_token_hash
        varchar ip_address
        varchar user_agent
        bool is_revoked
        timestamptz last_active_at
        timestamptz expires_at
        timestamptz created_at
        timestamptz updated_at
    }

    REGIONS {
        uuid id PK
        varchar name
        varchar district
        numeric latitude
        numeric longitude
        int area_hectares
        int farmers_count
    }

    CROPS {
        uuid id PK
        varchar name
        timestamp created_at
    }

    SPECIALTIES {
        uuid id PK
        varchar name
        varchar description
        timestamp created_at
    }

    FARMER_PROFILES {
        uuid user_id PK,FK
        uuid tenant_id FK
        uuid region_id FK
        varchar farm_size
        varchar location
        varchar state
        varchar lga
        real latitude
        real longitude
        varchar profile_picture
        varchar nin
        varchar gender
        timestamp date_of_birth
        int household_size
        int dependents
        varchar education_level
        varchar land_tenure
        varchar farm_photo
        jsonb crops
        varchar income_band
        jsonb shocks_experienced
        varchar support_received
        varchar market_access
        real distance_to_market
        real vulnerability_score
        varchar verification_status
        text rejection_reason
        timestamp created_at
        timestamp updated_at
    }

    FARMERS_CROPS {
        uuid farmer_id PK,FK
        uuid crop_id PK,FK
        timestamp created_at
    }

    FARMERS_ML_PROFILES {
        uuid id PK
        uuid farmer_id FK
        int household_size
        int household_max_education
        int head_gender
        real dependency_ratio
        int farming_experience_years
        bool has_extension_access
        bool received_assistance
        bool used_fertilizer
        bool received_credit
        bool has_veterinary_access
        real asset_score
        real digital_access_score
        real market_access_score
        real transport_cost
        real yield_value
        real postharvest_activity_score
        int shock_level
        int livestock_units
        jsonb metadata
        int survey_version
        timestamp last_surveyed_at
        timestamp created_at
        timestamp updated_at
    }

    FARMER_PREDICTIONS {
        uuid id PK
        uuid farmer_id FK
        uuid tenant_id FK
        varchar model_version
        varchar status
        varchar task_type
        varchar entity_type
        varchar entity_id
        jsonb input
        jsonb result
        real confidence
        int execution_time_ms
        text error_message
        timestamp created_at
        timestamp updated_at
    }

    CROP_HEALTH {
        uuid id PK
        uuid region_id FK
        uuid crop_id FK
        real ndvi_score
        real pest_pressure
        real disease_incidence
        real yield_forecast_pct
        varchar stage
        timestamp created_at
        timestamp updated_at
    }

    EXTENSION_WORKER_PROFILES {
        uuid id PK
        uuid user_id FK
        uuid tenant_id FK
        uuid region_id FK
        int active_cases
        timestamp created_at
        timestamp updated_at
    }

    EXTENSION_WORKER_SPECIALTIES {
        uuid worker_id PK,FK
        uuid specialty_id PK,FK
        timestamp created_at
    }

    OFFICE_USER_PROFILES {
        uuid id PK
        uuid user_id FK
        uuid tenant_id FK
        varchar employee_code
        varchar job_title
        varchar department
        varchar designation
        timestamp created_at
        timestamp updated_at
    }

    INTERVENTIONS {
        uuid id PK
        uuid tenant_id FK
        uuid region_id FK
        uuid extension_worker_id FK
        varchar title
        varchar type
        varchar status
        varchar scheduled_date
        text notes
        text outcome
        timestamp created_at
        timestamp updated_at
    }

    WEATHER_SNAPSHOTS {
        uuid id PK
        double latitude
        double longitude
        double temperature_c
        double humidity_percent
        double rainfall_mm
        double wind_speed_kmh
        double soil_moisture_percent
        double soil_temperature_c
        varchar soil_type
        double ph_level
        double nitrogen_ppm
        double phosphorus_ppm
        double potassium_ppm
        timestamp recorded_at
    }
```

## Notable schema facts confirmed live

- **`farmer_profiles.user_id` is both its primary key AND its foreign key to `users.id`** — a true
  1:1 extension table, not a separate-PK child table. `farmer_predictions.farmer_id`,
  `farmers_crops.farmer_id`, and `farmers_ml_profiles.farmer_id` all reference
  `farmer_profiles.user_id` (not a `farmer_profiles.id` — there isn't one).
- **`weather_snapshots` has zero foreign keys** — it's a standalone telemetry table, not tied to any
  tenant/region/farmer row directly; consumers correlate by lat/long + timestamp in application
  code, not a DB relationship.
- **Every tenant-scoped table now carries `tenant_id` directly** (Flyway `V5__direct_tenant_scoping.sql`,
  applied 2026-07-26). `farmer_profiles`, `extension_worker_profiles`, and `office_user_profiles`
  previously only scoped transitively through `user_id` → `users.tenant_id`; `farmer_predictions`
  had the column but nullable and unenforced. All four now have `tenant_id NOT NULL` + a FK to
  `tenants(id)` + a dedicated index, matching the pattern used by Shopify (`shop_id`) and other
  multi-tenant platforms: every table that's queried directly carries its own tenant column rather
  than relying on application code to remember a join. `get_current_user_profile()` (V6) was
  updated in lockstep to assert each profile row's `tenant_id` matches its owning user's, as a
  defense-in-depth check independent of the `user_id` join. Every repository query that previously
  joined through `users` for tenant filtering (`FarmerR2dbcRepository`,
  `ExtensionWorkerR2dbcRepository`) was rewritten to filter on the table's own `tenant_id` column.
- **`permissions` (id, name, description, created_at) and `role_permissions` (role_id,
  permission_id)** exist but have no non-DDL rows/usage confirmed from application code as of this
  diagram — see the in-flight note in the README.
