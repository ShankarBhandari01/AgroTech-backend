package com.farmerxential.agri.modules.auth.domain.usecase

import com.farmerxential.agri.modules.auth.domain.usecase.AuthService
import com.farmerxential.agri.modules.auth.dto.request.LoginRequest
import com.farmerxential.agri.modules.auth.dto.response.LoginResponse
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
