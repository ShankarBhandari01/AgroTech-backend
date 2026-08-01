package com.farmerxential.agri.modules.users.dto.response

import com.farmerxential.agri.modules.auth.domain.model.User
import java.time.LocalDateTime
import java.util.UUID

/** A role as the admin user list needs it — just the name is enough for the directory chip. */
data class RoleBrief(val name: String)

/**
 * The admin user-directory row: the plain user plus the role names assigned to them. The list
 * endpoint returns bare `users` rows (no roles), so the Roles column showed "—"; this carries the
 * roles so the UI can render them.
 */
data class AdminUserResponse(
    val id: UUID?,
    val tenantId: UUID,
    val firstName: String,
    val lastName: String,
    val email: String?,
    val phone: String,
    val address: String?,
    val status: String,
    val createdBy: UUID?,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime,
    val roles: List<RoleBrief>
) {
    companion object {
        fun from(user: User, roleNames: List<String>): AdminUserResponse = AdminUserResponse(
            id = user.id,
            tenantId = user.tenantId,
            firstName = user.firstName,
            lastName = user.lastName,
            email = user.email,
            phone = user.phone,
            address = user.address,
            status = user.status,
            createdBy = user.createdBy,
            createdAt = user.createdAt,
            updatedAt = user.updatedAt,
            roles = roleNames.map { RoleBrief(it) }
        )
    }
}
