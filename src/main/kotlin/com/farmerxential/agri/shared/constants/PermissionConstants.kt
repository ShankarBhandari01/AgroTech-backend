package com.farmerxential.agri.shared.constants

/**
 * Mirrors Nest's common/constants/permissions.ts RESOURCES/ACTIONS matrix — the base set of
 * `resource:action` permission strings every tenant gets, before any dynamic module-derived
 * resources are added on top (see RolesServiceImpl.getAllPermissions).
 */
object PermissionConstants {
    val RESOURCES = listOf("user", "role", "permission", "farmer", "crop", "alert", "report", "map", "settings")
    val ACTIONS = listOf("create", "read", "update", "delete", "manage")

    fun describe(resource: String, action: String): String =
        if (action == "manage") "Full access to all $resource operations" else "Can $action ${resource}s"
}
