package com.farmerxential.agri.modules.auth.dto.response

data class UserSessionInfo(
    val userId: String,
    val tenantId: String,
    val email: String?,
    val firstName: String = "",
    val lastName: String = "",
    val roles: List<String> = emptyList(),
    val loginTimeMs: Long = System.currentTimeMillis()
)
