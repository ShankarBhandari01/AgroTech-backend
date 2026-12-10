package com.farmerxential.agri.modules.users.domain.model

import com.fasterxml.jackson.annotation.JsonIgnore
import java.time.LocalDateTime
import java.util.UUID

/**
 * [passwordHash] carries @JsonIgnore because this domain model is returned directly as an API
 * response body (e.g. POST /auth/register's ApiResponse<User>) — losing that annotation here
 * would leak the password hash over the wire. email is unique per (tenant_id, email), not
 * globally — two tenants can have the same email.
 */
data class User(
    val id: UUID? = null,
    val tenantId: UUID,
    val firstName: String,
    val lastName: String,
    val email: String? = null,
    val phone: String,
    val address: String? = null,
    val state: String? = null,
    val lga: String? = null,
    val profilePicture: String? = null,
    val referenceNo: String? = null,
    val status: String = "active",
    @JsonIgnore
    val passwordHash: String,
    val createdBy: UUID? = null,
    val createdAt: LocalDateTime = LocalDateTime.now(),
    val updatedAt: LocalDateTime = LocalDateTime.now()
)
