package com.farmerxential.agri.core.security

import com.farmerxential.agri.core.enums.RoleEnum

object Authz {
    // Role groups (mirror RoleEnum names; validated at startup).
    const val ADMINS = "ADMIN,SUPER_ADMIN,OWNER"
    const val STAFF = "ADMIN,SUPER_ADMIN,EXTENSION_WORKER,OFFICE_USER,OWNER"
    const val MANAGERS = "ADMIN,SUPER_ADMIN,OFFICE_USER,OWNER"

    private const val CHECK = "@permissionChecker.check(authentication, '"

    // users
    const val USERS_READ = "$CHECK$ADMINS', 'users:read')"
    // Unified people-directory read — PERMISSION-FIRST (not role-gated) so a brand-new custom role that
    // is granted users:read or farmers:read works with no code change. MUST be a single reactive
    // Mono<Boolean> expression (a bare `hasAnyRole(...) or @bean.mono(...)` fails to evaluate because
    // it mixes a sync boolean with a Mono). Admins already hold users:read / *:*, so they still pass.
    // The controller then forces role=FARMER + own-created scope for callers who only hold farmers:read.
    const val USERS_DIRECTORY_READ =
        "@permissionChecker.hasAny(authentication, 'users:read', 'users:manage', 'farmers:read', 'farmers:manage')"

    // Photo upload — permission-first: anyone who may create/update a user or farmer may attach a
    // photo to that record. Single reactive Mono (see USERS_DIRECTORY_READ note).
    const val FILE_UPLOAD =
        "@permissionChecker.hasAny(authentication, 'users:create', 'users:update', 'users:manage', 'farmers:create', 'farmers:update', 'farmers:manage')"

    const val USERS_MANAGE = "$CHECK$ADMINS', 'users:manage')"
    const val USERS_UPDATE = "$CHECK$ADMINS', 'users:update')"
    const val USERS_DELETE = "$CHECK$ADMINS', 'users:delete')"
    const val USERS_CREATE = "$CHECK$ADMINS', 'users:create')"


    // farmers
    const val FARMERS_READ = "$CHECK$STAFF', 'farmers:read')"
    const val FARMERS_CREATE = CHECK + STAFF + "', 'farmers:create', 'farmers:manage')"
    const val FARMERS_UPDATE = CHECK + STAFF + "', 'farmers:update', 'farmers:manage')"
    const val FARMERS_DELETE = CHECK + MANAGERS + "', 'farmers:delete', 'farmers:manage')"
    const val FARMERS_MANAGE = CHECK + MANAGERS + "', 'farmers:manage')"
    const val FARMERS_REVIEW = CHECK + ADMINS + "', 'farmers:review')"

    // crops
    const val CROPS_READ = CHECK + STAFF + "', 'crop:read', 'crops:read')"
    const val CROPS_MANAGE = CHECK + MANAGERS + "', 'crop:manage', 'crops:manage')"

    // alerts
    const val ALERTS_READ = CHECK + STAFF + "', 'alert:read', 'alerts:read')"
    const val ALERTS_MANAGE = CHECK + MANAGERS + "', 'alert:manage', 'alerts:manage')"

    // interventions
    //
    // `reports:read` and `farmers:manage` are listed alongside the intervention permissions on
    // purpose. The `interventions` platform module is seeded (V11) but no role grants a permission
    // under it yet, and these checks are ANY-of — so without the fallbacks this whole resource
    // would 403 for every existing role on the day it ships. They can go once roles carry
    // `intervention:*`.
    const val INTERVENTIONS_READ = CHECK + STAFF + "', 'intervention:read', 'interventions:read', 'reports:read')"
    const val INTERVENTIONS_MANAGE = CHECK + MANAGERS + "', 'intervention:manage', 'interventions:manage', 'farmers:manage')"

    // sessions & presence
    //
    // Deliberately role-only, and deliberately NOT expressed through CHECK like everything else.
    // `check(auth, roles, perms)` is role AND permission, so routing this through it would require
    // a `sessions:*` permission that no role currently grants — which would lock every admin out
    // rather than tighten anything. It is also narrower than ADMINS: OWNER is excluded, matching
    // what AdminSessionApi has always enforced.
    //
    // Live session lists and tenant-wide presence are account-control surfaces, so widening this
    // is a policy decision, not a refactor. Changing it here changes it for every session and
    // presence route at once — which is the point of naming it rather than repeating the literal.
    const val SESSIONS_ADMIN = "hasAnyRole('ADMIN','SUPER_ADMIN')"

    // field tracking
    //
    // Its OWN gate, not SESSIONS_ADMIN and not USERS_READ. Where a member of staff physically was
    // is a different sensitivity from who is logged in, and today's Online-tab 403 is the standing
    // lesson in what one over-broad gate costs. Viewing someone's location is audited at the
    // controller; a worker reading their own trail needs no permission at all.
    const val FIELD_TRACKING_READ = CHECK + ADMINS + "', 'field:track')"

    // audit & reports
    // Reading a trail is PERMISSION-FIRST (not role-gated), the same shape as USERS_DIRECTORY_READ,
    // so an extension worker — or any custom role — granted audit:read can read one with no code
    // change. It was `check(ADMINS, 'audit:read', 'reports:read')`, and `check` is a CONJUNCTION: it
    // refuses on the role list before it ever looks at the permissions. Combined with the fact that
    // no `audit:read` permission row was ever seeded and `reports:read` was granted to nobody, that
    // made every audit endpoint unreachable for everyone except the `*:*` wildcard holders
    // (OWNER, SUPER_ADMIN). Even ADMIN got a 403. V51 seeds the permission; this opens the gate.
    //
    // This only decides who may ask. AdminAuditLogController decides what they get back: a caller
    // without users:read is scoped to the trail of farmers they registered themselves.
    // MUST be a single reactive Mono (see USERS_DIRECTORY_READ note).
    const val AUDIT_READ =
        "@permissionChecker.hasAny(authentication, 'audit:read', 'reports:read')"

    // The unscoped, tenant-wide dump and the write path. No createdBy scoping exists on these, so
    // they keep the original admin conjunction — permission-first here would hand a worker holding
    // audit:read every row in the tenant, which is the opposite of the point.
    const val AUDIT_ADMIN = CHECK + ADMINS + "', 'audit:read', 'reports:read')"
    const val REPORTS_READ = CHECK + STAFF + "', 'report:read', 'reports:read')"
    const val DASHBOARD_READ = CHECK + STAFF + "', 'dashboard:read')"

    // settings & roles
    const val SETTINGS_READ = CHECK + ADMINS + "', 'settings:read')"
    const val SETTINGS_MANAGE = CHECK + ADMINS + "', 'settings:manage')"
    const val ROLES_READ = CHECK + ADMINS + "', 'role:read', 'roles:read')"
    const val ROLES_MANAGE = CHECK + ADMINS + "', 'role:manage', 'roles:manage')"

    // map & gis
    const val MAP_READ = CHECK + STAFF + "', 'map:read')"

    // machine learning — running a prediction is a manager/admin action, NOT for extension workers.
    // PERMISSION-FIRST + future-proof: a dedicated `ml:run` permission (grant it to any role later, no
    // code change) OR today's `farmers:manage`. Single reactive Mono (no hasAnyRole/or-Mono mixing).
    const val ML_RUN = "@permissionChecker.hasAny(authentication, 'ml:run', 'farmers:manage')"

    // Reading one farmer's past assessments. A plain role check rather than the permission-first
    // `check(...)` shape used elsewhere, because that is role AND permission — a new `ml:history`
    // string nobody has been granted would deny everyone until the seed catches up. These are the
    // same three roles ADMIN_AUDIENCE pushes live results to, so who can see a score in the moment
    // and who can see it afterwards stay the same set. Swap to a permission once one is seeded.
    const val ML_HISTORY_READ = "hasAnyRole('ADMIN','SUPER_ADMIN','OWNER')"

    // Platform estate: managing OTHER organisations (approving sign-ups, suspending, deleting).
    // Deliberately NOT a plain role check. Every tenant seeds its own OWNER, so `hasAnyRole('OWNER')`
    // let the owner of any customer organisation administer the entire estate — and since anyone can
    // now self-register an organisation, that was open to the public. The test is which tenant the
    // caller belongs to, which they cannot forge; see PlatformOwnerCheckerImpl.
    const val PLATFORM_OWNERS = "SUPER_ADMIN,OWNER"
    const val PLATFORM_OWNER = "@platformOwner.check(authentication, '$PLATFORM_OWNERS')"

    /** Every distinct role group, for startup validation. */
    val ALL_ROLE_GROUPS = listOf(ADMINS, STAFF, MANAGERS, PLATFORM_OWNERS)
}
