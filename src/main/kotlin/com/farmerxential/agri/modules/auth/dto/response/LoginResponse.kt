package com.farmerxential.agri.modules.auth.dto.response

data class LoginResponse(
    val token: String,
    val refreshToken: String
)
