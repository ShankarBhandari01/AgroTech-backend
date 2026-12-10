package com.farmerxential.agri.core.enums

/**
 * Mirrors Nest's separate `Permission` const object (shared/constants/permissions.constants.ts) —
 * a second, singular-resource-named permission-string source ("agent:create" vs PermissionEnum's
 * "users:manage") that overlaps in concept but not in literal values with PermissionEnum above.
 * Nest itself only ever references AGENT_CREATE from this object (ExtensionWorker.controller.ts);
 * the rest of Nest's version (USER_CREATE, ROLE_CREATE, etc.) is unreferenced, so only the
 * actually-used value is ported here. Notably "agent:create" is never seeded into the permissions
 * table by Nest's own seed script (only PermissionEnum's values are) — see PermissionChecker's
 * KDoc for what that means for the endpoint that requires it.
 */
object Permission {
    const val AGENT_CREATE = "agent:create"
}
