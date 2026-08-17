package com.farmerxential.agri.modules.auth.dto

import java.util.UUID

data class AuthUserProjection(
    val userId: UUID,
    val tenantId: UUID,
    val email: String,
    val passwordHash: String,
    val roles: List<String>
)