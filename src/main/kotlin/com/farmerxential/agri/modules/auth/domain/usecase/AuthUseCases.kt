package com.farmerxential.agri.modules.auth.domain.usecase

import com.farmerxential.agri.modules.auth.domain.usecase.AuthService
import com.farmerxential.agri.modules.auth.dto.request.LoginRequest
import com.farmerxential.agri.modules.auth.dto.response.LoginResponse
import com.farmerxential.agri.modules.auth.dto.response.RefreshTokenResponse
import com.farmerxential.agri.modules.auth.domain.usecase.LoginMeta
import org.springframework.stereotype.Component

@Component
class LoginUseCase(
    private val authService: AuthService
) {
    suspend fun execute(request: LoginRequest, tenantHeader: String, meta: LoginMeta = LoginMeta()): LoginResponse {
        return authService.login(request, tenantHeader, meta)
    }
}

@Component
class RefreshTokenUseCase(
    private val authService: AuthService
) {
    // Renamed from userId — refresh is session-scoped now, not user-scoped (see AuthService).
    suspend fun execute(sessionId: String, refreshToken: String): RefreshTokenResponse {
        return authService.refreshToken(sessionId, refreshToken)
    }
}
