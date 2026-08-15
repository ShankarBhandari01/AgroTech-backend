package com.farmerxential.agri.modules.roles.dto.response

import com.farmerxential.agri.modules.roles.domain.model.Role
import java.time.LocalDateTime
import java.util.UUID

/** One permission link on a role — `permissionId` is what the UI's permission matrix matches on. */
data class RolePermissionBrief(val permissionId: UUID, val permissionName: String)

/**
 * A role plus the permissions currently assigned to it. The roles list previously returned bare
 * roles, so the permission matrix couldn't show which boxes were checked (and every toggle tried to
 * re-assign). `rolePermissions` fills that in.
 */
data class AdminRoleResponse(
    val id: UUID?,
    val tenantId: UUID?,
    val name: String,
    val description: String?,
    val createdAt: LocalDateTime?,
    val rolePermissions: List<RolePermissionBrief>
) {
    companion object {
        fun from(role: Role, perms: List<RolePermissionBrief>): AdminRoleResponse = AdminRoleResponse(
            id = role.id,
            tenantId = role.tenantId,
            name = role.name,
            description = role.description,
            createdAt = role.createdAt,
            rolePermissions = perms
        )
    }
}
