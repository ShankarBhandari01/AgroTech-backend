# FarmerXential Agri-SaaS — Kotlin Backend Documentation

Documentation for the Kotlin/Spring WebFlux backend behind the FarmerXential platform: a
multi-tenant agri-tech SaaS covering farmer and farm records, extension-worker (agronomist)
workflows, ML-driven crop/farmer risk prediction, earth-observation and weather data, and an admin
dashboard with reporting, RBAC and tenant management.

Start with the [root README](../README.md) for the runtime topology, request flow, build and deploy.
This folder is the detail behind it, in three kinds.

## Reference — current state, kept up to date

| Doc | Covers |
|---|---|
| [ARCHITECTURE.md](./ARCHITECTURE.md) | Gradle module split, layering convention, module map, multi-tenancy and row-level security, the ML prediction pipeline |
| [API_REFERENCE.md](./API_REFERENCE.md) | Every REST endpoint: method, path, auth, request/response shape |
| [SECURITY.md](./SECURITY.md) | JWT structure, RBAC, rate limiting, validation, security headers, WebSocket auth, resilience config |
| [DEPLOYMENT.md](./DEPLOYMENT.md) | Environment variables, Spring profiles, running locally, migrations |
| [RUNBOOK.md](./RUNBOOK.md) | Operations: incident triage, deploy, rollback, logs, database access, backups, Redis, known failures |
| [FRONTEND.md](./FRONTEND.md) | The companion Next.js app (`agri-ews`): server-side proxy, per-tab session model |
| [CHANGELOG.md](./CHANGELOG.md) | What was built and fixed, by theme |
| [REPO_ABOUT.md](./REPO_ABOUT.md) | Canonical copy of the GitHub About panel — description, topics, and the `gh` commands to reapply them |

## Diagrams

Plain Mermaid, so they render on GitHub and stay diffable in git. Built by reading the current
source of both repos (`agri-saas-kotlin-backend`, `agri-ews`) and querying the live `agrotech`
database — not from memory of what should be there.

| # | Diagram | Type |
|---|---|---|
| 00 | [System overview mind map](./diagrams/00-system-overview-mindmap.md) | `mindmap` |
| 01 | [Entity-relationship diagram](./diagrams/01-entity-relationship-diagram.md) | `erDiagram` |
| 02 | [Class diagrams (per module)](./diagrams/02-class-diagrams.md) | `classDiagram` |
| 03 | [Auth flow (login/refresh/logout/sessions)](./diagrams/03-flow-auth.md) | `sequenceDiagram` |
| 04 | [Registration switch-case (role → profile)](./diagrams/04-flow-registration-switchcase.md) | `flowchart` |
| 05 | [ML prediction pipeline](./diagrams/05-flow-ml-prediction-pipeline.md) | `sequenceDiagram` + `flowchart` |
| 06 | [Use-case diagram (roles × capabilities)](./diagrams/06-use-case-diagram.md) | `flowchart` |
| 07 | [Frontend architecture](./diagrams/07-frontend-architecture.md) | `flowchart` |

## Plans and designs — point in time

[`plans/`](./plans/) holds design notes, implementation plans and analyses, dated in the filename.
They record what was decided and why, and are **not** maintained afterwards: where one disagrees
with the reference docs above or with the code, the code wins.

The two undated ones are large enough to be worth naming: [NOTIFICATIONS_PLAN.md](./plans/NOTIFICATIONS_PLAN.md)
(the outbox delivery design) and [SENTINEL_GLOBE_PLAN.md](./plans/SENTINEL_GLOBE_PLAN.md) (the
Sentinel tile proxy and globe).
