package com.farmerxential.agri.modules.roles.data.entity

import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

@Table("permissions")
data class PermissionEntity(
    @Id
    val id: UUID? = null,

    @Column("name")
    val name: String,

    @Column("description")
    val description: String? = null,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now()
)

@Table("role_permissions")
data class RolePermissionEntity(
    @Column("role_id")
    val roleId: UUID,

    @Column("permission_id")
    val permissionId: UUID
)
