package com.farmerxential.agri.modules.roles.data.entity

import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

@Table("user_roles")
data class UserRoleEntity(
    @Column("user_id")
    val userId: UUID,

    @Column("role_id")
    val roleId: UUID,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now()
)
