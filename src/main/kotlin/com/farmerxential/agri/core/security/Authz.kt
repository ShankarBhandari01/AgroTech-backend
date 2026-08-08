package com.farmerxential.agri.core.security

import com.farmerxential.agri.core.enums.RoleEnum
import jakarta.annotation.PostConstruct
import org.springframework.stereotype.Component

/**
 * Central, reusable @PreAuthorize expression fragments, so controllers stop repeating role lists and
 * the `@permissionChecker.check(...)` boilerplate. Each constant is a full expression combining a
 * role gate AND a `resource:action` permission gate in one Mono call (see [PermissionChecker.check]
 * for why the two must live in a single reactive expression).
 *
 * These MUST be compile-time `const` — annotation arguments can't be `RoleEnum.name` or a list
 * lookup — so the role tokens are string literals. To keep [RoleEnum] the source of truth anyway,
 * [AuthzRoleValidator] asserts at startup that every token here is a real role, failing fast on a
 * typo or a renamed/removed role. Permission names are `resource:action`; `resource` is plural
 * (`users`, `farmers`) to match the permissions actually granted to roles in the DB.
 */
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
    const val AUDIT_READ = CHECK + ADMINS + "', 'audit:read', 'reports:read')"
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

/**
 * Fails application startup if any role token in [Authz] isn't a real [RoleEnum] value — so the
 * const authorization strings can never silently drift from the enum.
 */
@Component
class AuthzRoleValidator {
    @PostConstruct
    fun validate() {
        val validRoles = RoleEnum.entries.map { it.name }.toSet()
        val unknown = Authz.ALL_ROLE_GROUPS
            .flatMap { it.split(",") }
            .map { it.trim() }
            .filter { it.isNotEmpty() && it !in validRoles }
            .distinct()
        require(unknown.isEmpty()) {
            "Authz references role(s) not in RoleEnum: $unknown (valid: $validRoles)"
        }
    }
}
