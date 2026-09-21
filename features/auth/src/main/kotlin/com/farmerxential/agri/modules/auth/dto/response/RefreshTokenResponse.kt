package com.farmerxential.agri.modules.auth.dto.response

data class RefreshTokenResponse(
    val token: String,
    val refreshToken: String
)
