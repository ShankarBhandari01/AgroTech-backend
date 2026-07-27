package com.farmerxential.agri.modules.roles.data.entity

import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

/**
 * name is globally unique despite the tenant_id column — in practice all roles are created under
 * the single platform-owner tenant (RolesService resolves it automatically), not per-tenant.
 */
@Table("roles")
data class RoleEntity(
    @Id
    val id: UUID? = null,

    @Column("tenant_id")
    val tenantId: UUID,

    @Column("name")
    val name: String,

    @Column("description")
    val description: String? = null,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now()
)

@Table("user_roles")
data class UserRoleEntity(
    @Column("user_id")
    val userId: UUID,

    @Column("role_id")
    val roleId: UUID,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now()
)
