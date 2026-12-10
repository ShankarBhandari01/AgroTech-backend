package com.farmerxential.agri.contracts.identity

import java.util.UUID

data class AuthUserProjection(
    val userId: UUID,
    val tenantId: UUID,
    val email: String,
    val passwordHash: String,
    val roles: List<String>
)