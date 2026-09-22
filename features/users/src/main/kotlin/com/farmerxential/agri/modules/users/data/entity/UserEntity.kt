package com.farmerxential.agri.modules.users.data.entity

import com.fasterxml.jackson.annotation.JsonIgnore
import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

/** email is unique per (tenant_id, email), not globally — two tenants can have the same email. */
@Table("users")
data class UserEntity(
    @Id
    val id: UUID? = null,

    @Column("tenant_id")
    val tenantId: UUID,

    @Column("first_name")
    val firstName: String,

    @Column("last_name")
    val lastName: String,

    @Column("email")
    val email: String? = null,

    @Column("phone")
    val phone: String,

    @Column("address")
    val address: String? = null,

    @Column("state")
    val state: String? = null,

    @Column("lga")
    val lga: String? = null,

    @Column("profile_picture")
    val profilePicture: String? = null,

    @Column("reference_no")
    val referenceNo: String? = null,

    @Column("status")
    val status: String = "active",

    @Column("password_hash")
    @JsonIgnore
    val passwordHash: String,

    @Column("created_by")
    val createdBy: UUID? = null,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now(),

    @Column("updated_at")
    val updatedAt: LocalDateTime = LocalDateTime.now()
)
