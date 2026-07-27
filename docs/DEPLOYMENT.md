# Deployment

## Environment variables

Loaded automatically from a `.env` file at the project root (`spring.config.import:
"optional:file:.env[.properties]"` — no dotenv library needed). Copy `.env.example` to `.env` for
local development.

| Variable | Default (base `application.yml`) | Notes |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | — | `dev` / `uat` / `prod` |
| `DB_HOST` / `DB_PORT` / `DB_NAME` / `DB_USER` / `DB_PASSWORD` | `localhost` / `5432` / `agrotech` / `postgres` / `postgres` | Used for both R2DBC (app) and JDBC (Flyway) connections |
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

# 3. Run
./gradlew bootRun
# or, if the wrapper isn't present:
gradle bootRun

# Compile + test only
gradle compileKotlin compileTestKotlin test
```

The app listens on port `8080` by default, with the WebFlux base path `/api/v1` — so
`http://localhost:8080/api/v1/auth/login`, etc.

## Database migrations

Flyway is baselined at version `1` (`baseline-on-migrate: true`, `baseline-version: "1"`) against
the already-existing `agrotech` schema created by the original NestJS backend's Drizzle
migrations — Flyway does not own or replay that schema, it only tracks Kotlin-side additions layered
on top:

| Migration | Adds |
|---|---|
| `V2__weather_snapshots.sql` | The one Kotlin-owned index on `weather_snapshots` |
| `V3__authenticate_user_function.sql` | `authenticate_user(tenant_id, email)` — single-round-trip login lookup (user + role names) |
| `V4__get_current_user_profile_function.sql` | `get_current_user_profile(user_id)` — single-round-trip `/auth/me` data (tenant, roles+permissions, extension-worker/farmer/office profile as nested `jsonb`) |

The `user_sessions` table (used for self-service multi-device session management) already exists
in the shared database from the original NestJS backend's own migrations — no new Flyway migration
was needed for it.

## Reverse proxy requirement (uat/prod)

Both `uat` and `prod` set `server.forward-headers-strategy: framework`. Without it, Spring never
sees a request as secure when TLS is terminated at a reverse proxy/load balancer in front of the
app (it only observes the plain-HTTP hop from the proxy) — HSTS silently never gets added, and any
secure-cookie/redirect logic can't distinguish HTTP from HTTPS at all.
