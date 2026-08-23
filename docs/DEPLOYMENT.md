# Deployment

## Environment variables

Loaded automatically from a `.env` file at the project root (`spring.config.import:
"optional:file:.env[.properties]"` — no dotenv library needed). Copy `.env.example` to `.env` for
local development.

| Variable | Default (base `application.yml`) | Notes |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | — | `dev` / `uat` / `prod` |
| `DB_HOST` / `DB_PORT` / `DB_NAME` / `DB_USER` / `DB_PASSWORD` | `localhost` / `5432` / `agrotech` / `postgres` / `postgres` | Schema owner. Runs Flyway (JDBC) and owns the DDL |
| `DB_APP_USER` / `DB_APP_PASSWORD` | `agri_app` / empty | The role the app connects as over R2DBC. Non-superuser on purpose — a superuser bypasses every row-level-security policy. Created by `V31`, granted LOGIN by `V35`; set the password per environment (`ALTER ROLE agri_app PASSWORD '…'`), never in a migration |
| `NOTIFICATIONS_ENABLED` | `false` | Master switch for outbox delivery. Both channels default to a `log` provider, so nothing leaves a machine without a real provider and key |
| `NOTIFICATIONS_EMAIL_PROVIDER` / `RESEND_API_KEY` / `SMTP_*` | `log` | Email channel: `log`, `resend`, or SMTP (`spring.mail.*`) |
| `NOTIFICATIONS_SMS_PROVIDER` / `TERMII_API_KEY` / `TERMII_SENDER_ID` | `log` | SMS channel: `log` or `termii` |
| `FRONTEND_BASE_URL` | `http://localhost:3000` | Where activation and reset links point. A wrong value looks to the recipient like a broken account |
| `REGISTRATION_RETENTION_CRON` | `0 15 3 * * *` | Purges registration drafts (30 days from last edit) and idempotency keys (24 hours). 03:15 sits after the 02:15 backup and clear of the notification purges |
| `REDIS_HOST` / `REDIS_PORT` | `localhost` / `6379` | |
| `JWT_SECRET` | shipped dev value | **No default in `uat`/`prod`** — app fails to start without a real value in those profiles |
| `JWT_EXPIRATION_MS` | `86400000` (24h) | |
| `JWT_ISSUER` | `farmerxential-agri-api` | |
| `JWT_AUDIENCE` | `farmerxential-agri-clients` | |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:3001` | Comma-separated |
| `COOKIE_SECURE` | `true` | Must be `false` for local plain-`http://localhost` dev |
| `RATE_LIMIT_AUTH_LIMIT` / `RATE_LIMIT_AUTH_WINDOW_SECONDS` | `10` / `60` | |
| `RATE_LIMIT_DEFAULT_LIMIT` / `RATE_LIMIT_DEFAULT_WINDOW_SECONDS` | `100` / `60` | |
| `FASTAPI_ML_URL` | `http://localhost:8000` | |
| `SOILGRIDS_URL` / `NASA_POWER_URL` / `OPEN_METEO_URL` | public defaults | |
| `CHIRPS_URL` / `GDO_URL` / `SENTINEL_*` | empty | Optional — those clients `check()`-guard and fail gracefully (with a resilience4j fallback) if unset |

## Spring profiles

| Profile | Cookie secure | CORS | Logging | Notes |
|---|---|---|---|---|
| `dev` | `false` | `localhost:3000,3001` | root INFO, app DEBUG, Spring Security DEBUG | Local development; allows the shipped default JWT secret |
| `uat` | `true` | `CORS_ALLOWED_ORIGINS` (default `localhost:3001`) | root INFO, app DEBUG | Requires a real `JWT_SECRET`; sets `server.forward-headers-strategy: framework` for correct HTTPS detection behind a reverse proxy |
| `prod` | `true` | `CORS_ALLOWED_ORIGINS` (no default — must be set) | root WARN, app INFO | Same JWT/forward-headers requirements as `uat`; drops `env` from the exposed actuator endpoints |

## Running locally

```bash
# 1. Copy and fill in .env
cp .env.example .env

# 2. Ensure Postgres (agrotech DB) and Redis are running and reachable per .env

# 3. Run — this repo ships gradle/wrapper/ but no gradlew script
java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain bootRun
# or, with a Gradle 8.14.5 installation:
gradle bootRun

# Compile + test only (all three modules)
gradle compileKotlin compileTestKotlin test
```

`bootRun`/`bootJar` exist on `:app` only — it is the one module the Spring Boot plugin is applied
to, so the root-level task resolves there.

The app listens on port `8080` by default, with the WebFlux base path `/api/v1` — so
`http://localhost:8080/api/v1/auth/login`, etc.

## Database migrations

Flyway is baselined at version `1` (`baseline-on-migrate: true`, `baseline-version: "1"`) against
the already-existing `agrotech` schema created by the original NestJS backend's Drizzle
migrations — Flyway does not own or replay that schema, it only tracks Kotlin-side additions layered
on top:

Migrations live in `app/src/main/resources/db/migration/` and currently run `V2`–`V46`. By theme:

| Migrations | Add |
|---|---|
| `V2`–`V4` | The Kotlin-owned index on `weather_snapshots`, and the two single-round-trip SQL functions: `authenticate_user(tenant_id, email)` for login and `get_current_user_profile(user_id)` for `/auth/me` |
| `V5`–`V12` | Direct tenant scoping, Nigeria region seed, the Sentinel tile cache, alerts, platform modules and granular farmer permissions |
| `V13`–`V21` | The farmer/farm normalization: farms split into their own 1:N table, region moved onto the farm, structured addresses, uploaded media and farm-photo verification |
| `V22`–`V31` | Tenant codes and contact details, user reference numbers, field tracking with shift auto-close, per-tenant roles, the notification tables, and the non-superuser `agri_app` role |
| `V32`–`V37`, `V40`–`V41` | Row-level security, table by table, plus the platform-scope predicate. See [ARCHITECTURE.md](./ARCHITECTURE.md#multi-tenancy) |
| `V38`–`V39`, `V42`–`V43` | Intervention lifecycle, the notification inbox, and activity-log enrichment + partitioning |
| `V44` | Nulls the `'Unknown IP'` / `'Unknown Device'` placeholders that older sign-in rows recorded as though they were real values |
| `V45`–`V46` | Registration drafts (an unfinished farmer registration held as `jsonb`, plus `uploaded_media.retain_until` so its photos outlive the staging sweep) and idempotency keys for registration |

The `user_sessions` table (used for self-service multi-device session management) already exists
in the shared database from the original NestJS backend's own migrations — no new Flyway migration
was needed for it.

## Reverse proxy requirement (uat/prod)

Both `uat` and `prod` set `server.forward-headers-strategy: framework`. Without it, Spring never
sees a request as secure when TLS is terminated at a reverse proxy/load balancer in front of the
app (it only observes the plain-HTTP hop from the proxy) — HSTS silently never gets added, and any
secure-cookie/redirect logic can't distinguish HTTP from HTTPS at all.
