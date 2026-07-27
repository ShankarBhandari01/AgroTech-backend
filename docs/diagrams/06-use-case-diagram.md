# Use-Case Diagram — Roles × Capabilities

Source: `common/enums/RoleEnum.kt` (7 roles) cross-referenced against a repo-wide grep of every
`@PreAuthorize` expression on every controller, read directly (2026-07-26). This corrects the
`README.md` note from an earlier pass in this doc set, which called permission-based
authorization "only half-landed" — as of this read it is **fully implemented and enforced**:
`PermissionChecker.kt` exists as a named Spring bean (`@Component("permissionChecker")`) and is
invoked from `@PreAuthorize` SpEL in `UsersController.kt` and `ExtensionWorkerController.kt`
alongside role checks, not instead of them.

Two independent axes gate every route: **role** (`hasRole`/`hasAnyRole`, from the JWT's `roles`
claim) and, on top of that for a subset of routes, **permission** (`resource:action` strings,
resolved fresh from Postgres per-request by `PermissionChecker`, with `*:*` as a universal bypass
and a trailing `:*` on the required side matching any permission sharing that resource prefix).
Where both are present they're combined with **AND** — a caller must hold the role *and* the
permission.

```mermaid
flowchart LR
    subgraph Actors
        SA([SUPER_ADMIN])
        AD([ADMIN])
        OW([OWNER])
        EW([EXTENSION_WORKER])
        OU([OFFICE_USER])
        FA([FARMER])
        GU([GUEST])
    end

    subgraph "Auth & Session — self-service, any authenticated user"
        UC1[["Login / Refresh / Logout"]]
        UC2[["Manage own multi-device sessions\n(/auth/sessions*)"]]
    end
    SA --> UC1
    AD --> UC1
    OW --> UC1
    EW --> UC1
    OU --> UC1
    FA --> UC1
    UC1 --> UC2

    subgraph "Tenant & Platform Management"
        UC3[["View / update tenant settings\n(/admin-dashboard/settings)"]]
        UC4[["Full tenant CRUD\n(/admin-dashboard/tenants-manage)\nrole: SUPER_ADMIN, OWNER only"]]
    end
    AD --> UC3
    SA --> UC3
    SA --> UC4
    OW --> UC4

    subgraph "Reference Data"
        UC5[["Manage regions / specialties\nrole: ADMIN, SUPER_ADMIN, OWNER"]]
        UC6[["View crops (read-only)"]]
    end
    AD --> UC5
    SA --> UC5
    OW --> UC5
    AD --> UC6
    SA --> UC6

    subgraph "Farmers & Extension Workers"
        UC7[["Register / bulk-register farmers"]]
        UC8[["Review / approve / reject farmer profile"]]
        UC9[["Register extension worker\nrole: ADMIN + permission agent:create"]]
        UC10[["View farmers\npermission: farmers:read"]]
    end
    EW --> UC7
    AD --> UC7
    OU --> UC8
    AD --> UC8
    AD --> UC9
    EW --> UC10
    OU --> UC10
    AD --> UC10
    OW --> UC10

    subgraph "Users & Permissions Admin\n(UsersController — role AND permission)"
        UC11[["List / view users\npermission: users:read"]]
        UC12[["Create / update / delete user\npermission: users:manage"]]
        UC13[["Manage roles, permissions, modules\n(RolesController, /admin-dashboard/roles|permissions|modules)\nrole: ADMIN, SUPER_ADMIN (class-level)"]]
    end
    AD --> UC11
    SA --> UC11
    OW --> UC11
    AD --> UC12
    SA --> UC12
    OW --> UC12
    AD --> UC13
    SA --> UC13

    subgraph "ML Predictions"
        UC14[["Trigger coldstart / farmer prediction"]]
        UC15[["Trigger system-wide crop-health inference\n(GET /ml/crop-health)"]]
    end
    EW --> UC14
    AD --> UC14
    AD --> UC15
    SA --> UC15

    subgraph "Dashboard, Reports, Audit"
        UC16[["Dashboard widgets, reports, interventions\nrole: ADMIN, SUPER_ADMIN\n(OWNER on mutations/reports)"]]
        UC17[["View audit logs — admin-wide\n(/admin-dashboard/audit-logs)"]]
        UC18[["View own audit logs\n(/audit-logs, tenant-scoped)"]]
        UC19[["View / revoke all sessions — admin-wide\n(/admin-dashboard/sessions)"]]
    end
    AD --> UC16
    SA --> UC16
    OW --> UC16
    AD --> UC17
    SA --> UC17
    OU --> UC18
    FA --> UC18
    AD --> UC19
    SA --> UC19

    GU -.->|no capabilities — pre-login only| UC1
```

## Permission strings actually enforced (verified via grep, not inferred)

| Controller | Route | Role check | Permission check |
|---|---|---|---|
| `UsersController` | `GET /users`, `GET /users/{id}` | `ADMIN,SUPER_ADMIN,OWNER` | `users:read` |
| `UsersController` | `POST/PATCH/DELETE /users` | `ADMIN,SUPER_ADMIN,OWNER` | `users:manage` |
| `UsersController` | farmer-list routes | `ADMIN,SUPER_ADMIN,EXTENSION_WORKER,OFFICE_USER,OWNER` | `farmers:read` |
| `UsersController` | farmer-review route | (same set) | `farmers:review` |
| `ExtensionWorkerController` | `POST /extension-workers` | `hasRole('ADMIN')` | `agent:create` |
| `RolesController` | every route (class-level) | `ADMIN,SUPER_ADMIN` | — (role-only) |
| `AdminTenantController` | tenants-manage CRUD | `SUPER_ADMIN,OWNER` | — (role-only) |

`RolesController` was fixed this pass (2026-07-26): it previously had no class-level guard and
only 2 of its 8 routes carried any `@PreAuthorize` at all — since the exchange-level security
filter is deliberately `permitAll` everywhere (method security is the only gate, see
`SecurityConfig`'s own comment), that meant role/permission/module creation and listing were
reachable by **any caller, including unauthenticated ones**. It was also mounted at a bare
`/roles` instead of Nest's real `/admin-dashboard` prefix, and its two guarded routes were
over-restricted to `SUPER_ADMIN` only where Nest allows `ADMIN` too. All three are now corrected
to match Nest exactly, and the frontend's `dashboard-api.service.ts` (which had been adapted to
call the wrong `/roles` path) was updated to call `/admin-dashboard/roles` etc. Nest's
auto-seeding of missing `resource:action` permissions (base matrix + one resource per
dynamically-created module) on every `GET /admin-dashboard/permissions` was also ported —
previously `RolesServiceImpl.getAllPermissions()` was a plain passthrough with no seeding.

All combined via Spring's reactive method security: `@PreAuthorize("hasAnyRole('X','Y') and
@permissionChecker.hasAny(authentication, 'resource:action')")` — the permission clause calls the
`Mono<Boolean>`-returning bean method directly in SpEL, which reactive `@PreAuthorize` supports
natively (no adapter code needed).

## Actor definitions (from `RoleEnum.kt`)

- **SUPER_ADMIN** — platform-level super-user; only role that can manage tenants-manage CRUD and
  assign roles/permissions.
- **ADMIN** — tenant-scoped administrator; the broadest day-to-day operational role.
- **OWNER** — tenant owner; treated as equivalent to ADMIN for most dashboard/tenant routes, plus
  included in tenant-manage CRUD alongside SUPER_ADMIN.
- **EXTENSION_WORKER** — field agent; registers/views farmers, triggers predictions.
- **OFFICE_USER** — back-office staff; reviews farmer profiles, views own audit logs.
- **FARMER** — end beneficiary; self-service auth/session + own audit log only.
- **GUEST** — unauthenticated; can only reach `/auth/login`, `/auth/register`, `/auth/refresh`.
