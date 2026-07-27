# FarmerXential Agri-SaaS — Kotlin Backend Documentation

This is the documentation set for the Kotlin/Spring WebFlux backend that powers the FarmerXential
platform: a multi-tenant agri-tech SaaS covering farmer profile management, extension-worker
(agronomist) workflows, ML-driven crop/farmer risk prediction, and an admin dashboard with
reporting and tenant management. It is a from-scratch reactive port of an earlier NestJS backend
(`agri-saas-backend`), built endpoint-by-endpoint against the same shared PostgreSQL schema, then
hardened to a production-grade security/reliability bar.

## Where to go next

| Doc | Covers |
|---|---|
| [ARCHITECTURE.md](./ARCHITECTURE.md) | Module map, layering convention, multi-tenancy, the ML prediction pipeline |
| [API_REFERENCE.md](./API_REFERENCE.md) | Every REST endpoint: method, path, auth, request/response shape |
| [SECURITY.md](./SECURITY.md) | JWT structure, RBAC, rate limiting, validation, security headers, resilience config |
| [DEPLOYMENT.md](./DEPLOYMENT.md) | Environment variables, Spring profiles, running locally, migrations |
| [FRONTEND.md](./FRONTEND.md) | The companion Next.js app: server-side proxy, per-tab session model |
| [CHANGELOG.md](./CHANGELOG.md) | What was built and fixed, by theme |

## High-level architecture

The backend runs on Spring WebFlux (fully reactive, Netty-based) with Kotlin coroutines as the
concurrency model (`suspend fun` throughout, bridged to Reactor via `kotlinx-coroutines-reactor`).
Persistence is R2DBC against PostgreSQL — the schema itself is owned by the original NestJS
backend's Drizzle migrations (a shared `agrotech` database), with Flyway layered on top
(`baseline-on-migrate`) purely for the Kotlin-side additions (a few SQL functions and one new
table). Redis, via Redisson, backs sessions, the prediction job queue, and rate limiting.
Authentication is stateless JWT (HS256) validated through Spring Security's own OAuth2 Resource
Server support, with authorization expressed per-endpoint via `@PreAuthorize`. External ML/weather/
earth-observation API calls go through resilience4j (circuit breaker, retry, bulkhead, timeout).
