package com.farmerxential.agri.modules.roles.data.entity

import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.util.UUID

@Table("role_permissions")
data class RolePermissionEntity(
    @Column("role_id")
    val roleId: UUID,

    @Column("permission_id")
    val permissionId: UUID
)
