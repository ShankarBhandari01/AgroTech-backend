package com.farmerxential.agri.modules.auth.domain.usecase

import com.farmerxential.agri.modules.auth.domain.usecase.AuthService
import com.farmerxential.agri.modules.auth.dto.response.RefreshTokenResponse
import org.springframework.stereotype.Component

@Component
class RefreshTokenUseCase(
    private val authService: AuthService
) {
    // Renamed from userId — refresh is session-scoped now, not user-scoped (see AuthService).
    suspend fun execute(sessionId: String, refreshToken: String): RefreshTokenResponse {
        return authService.refreshToken(sessionId, refreshToken)
    }
}
