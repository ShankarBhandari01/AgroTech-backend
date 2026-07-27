package com.farmerxential.agri.modules.auth.usecases

import com.farmerxential.agri.modules.roles.domain.model.Permission
import com.farmerxential.agri.modules.auth.service.AuthService
import com.farmerxential.agri.modules.auth.dto.request.LoginRequest
import com.farmerxential.agri.modules.auth.dto.response.LoginResponse
import com.farmerxential.agri.modules.auth.dto.response.RefreshTokenResponse
import com.farmerxential.agri.modules.auth.service.LoginMeta
import com.farmerxential.agri.modules.roles.domain.port.PermissionRepositoryPort
import com.farmerxential.agri.modules.roles.domain.port.RoleRepositoryPort
import kotlinx.coroutines.flow.Flow
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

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

@Component
class AssignPermissionsToRoleUseCase(
    private val roleRepository: RoleRepositoryPort,
    private val permissionRepository: PermissionRepositoryPort
) {

    @Transactional
    suspend fun execute(roleId: UUID, permissionIds: List<UUID>) {
        roleRepository.findById(roleId)
            ?: throw IllegalArgumentException("Role not found with ID $roleId")

        permissionIds.forEach { permissionId ->
            permissionRepository.findById(permissionId)
                ?: throw IllegalArgumentException("Permission not found with ID $permissionId")
        }

        permissionIds.forEach { permissionId ->
            permissionRepository.assignPermissionToRole(roleId, permissionId)
        }
    }
}

@Component
class GetPermissionsForRoleUseCase(
    private val permissionRepository: PermissionRepositoryPort
) {
    fun execute(roleId: UUID): Flow<Permission> {
        return permissionRepository.findPermissionsByRoleId(roleId)
    }
}
