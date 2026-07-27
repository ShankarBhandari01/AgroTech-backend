# System Diagrams Index

Visual companion to the prose docs in `docs/` (`ARCHITECTURE.md`, `API_REFERENCE.md`,
`SECURITY.md`). Every diagram here is plain Mermaid — renders natively on GitHub, GitLab, VS Code
(with a Mermaid extension), and Obsidian, and stays diffable in git.

All diagrams were built by reading the actual current source of both repos
(`agri-saas-kotlin-backend`, `agri-ews`) and querying the live `agrotech` PostgreSQL database
directly — not from memory of what "should" be there. Where something was found mid-change by a
concurrently running task, it's flagged **in-flight** rather than presented as settled fact.

| # | Diagram | File | Type |
|---|---|---|---|
| 00 | System overview mind map | [00-system-overview-mindmap.md](./00-system-overview-mindmap.md) | `mindmap` |
| 01 | Entity-relationship diagram | [01-entity-relationship-diagram.md](./01-entity-relationship-diagram.md) | `erDiagram` |
| 02 | Class diagrams (per module) | [02-class-diagrams.md](./02-class-diagrams.md) | `classDiagram` |
| 03 | Auth flow (login/refresh/logout/sessions) | [03-flow-auth.md](./03-flow-auth.md) | `sequenceDiagram` |
| 04 | Registration switch-case (role → profile) | [04-flow-registration-switchcase.md](./04-flow-registration-switchcase.md) | `flowchart` |
| 05 | ML prediction pipeline | [05-flow-ml-prediction-pipeline.md](./05-flow-ml-prediction-pipeline.md) | `sequenceDiagram` + `flowchart` |
| 06 | Use-case diagram (roles × capabilities) | [06-use-case-diagram.md](./06-use-case-diagram.md) | `flowchart` |
| 07 | Frontend architecture (Next.js) | [07-frontend-architecture.md](./07-frontend-architecture.md) | `flowchart` |

## Status as of the full diagram set (2026-07-26)

All 9 diagrams are now complete. Everything below was verified against current source, not
inferred:

- ✅ Multi-device sessions (`DeviceSessionService`, `SessionController`) — landed and wired in.
- ✅ Bulk farmer creation (`POST /farmers/all`) — landed (`FarmerController.kt`).
- ✅ Crop-health inference (`MLTaskType.CROP_HEALTH`, `GET /ml/crop-health`) — landed end-to-end.
- ✅ **Permission-based authorization is fully implemented and enforced**, not role-only.
  `PermissionChecker` (`common/security/PermissionChecker.kt`) is a named Spring bean
  (`@Component("permissionChecker")`) resolving `resource:action` permissions fresh from Postgres
  per request, invoked from `@PreAuthorize` SpEL — e.g.
  `@PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER') and @permissionChecker.hasAny(authentication, 'users:read')")`
  in `UsersController.kt` and `ExtensionWorkerController.kt`. See
  [06-use-case-diagram.md](./06-use-case-diagram.md) for the full enforcement matrix. (An earlier
  pass of this note called this "only half-landed" — that was true mid-flight but is now stale;
  corrected here.)
- ✅ **Direct tenant-scoping on every tenant-owned table** (Flyway `V5`/`V6`, applied 2026-07-26):
  `farmer_profiles`, `extension_worker_profiles`, `office_user_profiles`, `farmer_predictions` all
  carry `tenant_id NOT NULL` + FK + index directly now, instead of three of them relying on a join
  through `users.tenant_id`. See the "Notable schema facts" section of
  [01-entity-relationship-diagram.md](./01-entity-relationship-diagram.md).
- ✅ Frontend proxy architecture, per-tab `sessionStorage` isolation, the URL-doubling/retry-storm
  fixes, and the refresh-route cross-user-leak fix — all documented in
  [07-frontend-architecture.md](./07-frontend-architecture.md), verified directly against
  `http-client.ts`, `retry-interceptor.ts`, `session/refresh/route.ts`, `server/api.ts`,
  `proxy/[...path]/route.ts`, `session.ts`, and `session-sync.ts`.

## ⚠️ Diagram 02 (class diagrams) is now stale — full Clean Architecture conversion (2026-07-26)

**After this diagram set was drawn**, every backend module was converted to full ports & adapters:
`Controller → Service (interface)` became `Controller → UseCase (domain/usecase, depends on a
domain/port interface) → RepositoryAdapter (data/repository, implements the port) → R2DBC
repository → data/entity`. Plain business models (`domain/model`) now sit between the use case and
the persistence entity — e.g. `RegionServiceImpl` now depends on `RegionRepositoryPort` and works
with a `Region` domain object, never the `RegionEntity` R2DBC class directly. `02-class-diagrams.md`
still shows the *previous* shape (`Controller → Service → Repository`, no domain/port/adapter
layer) and needs a full redraw to be accurate — flagging that explicitly here rather than letting
it silently read as current. See `ARCHITECTURE.md`'s "Layering convention" section (updated
2026-07-26) for the accurate, current shape in the meantime, including the documented exceptions
(join tables, `FarmerPrediction`'s `Json` fields, `User.passwordHash`, and the deliberately
deferred `UserSessionEntity`/session machinery).
