package com.farmerxential.agri.modules.auth.domain.usecase

import com.farmerxential.agri.modules.auth.dto.request.LoginRequest
import com.farmerxential.agri.modules.auth.dto.response.LoginResponse
import com.farmerxential.agri.modules.auth.dto.response.RefreshTokenResponse

interface AuthService {
    suspend fun login(request: LoginRequest, tenantIdHeader: String, meta: LoginMeta = LoginMeta()): LoginResponse
    suspend fun refreshToken(sessionId: String, presentedRefreshToken: String): RefreshTokenResponse
}
