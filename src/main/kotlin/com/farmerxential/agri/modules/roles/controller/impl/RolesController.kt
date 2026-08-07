package com.farmerxential.agri.modules.roles.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.auth.usecases.AssignPermissionsToRoleUseCase
import com.farmerxential.agri.modules.auth.usecases.GetPermissionsForRoleUseCase
import com.farmerxential.agri.modules.roles.controller.RolesApi
import com.farmerxential.agri.modules.roles.domain.model.Permission
import com.farmerxential.agri.modules.roles.domain.model.PlatformModule
import com.farmerxential.agri.modules.roles.domain.model.Role
import com.farmerxential.agri.modules.roles.domain.usecase.RolesService
import com.farmerxential.agri.modules.roles.dto.response.AdminRoleResponse
import com.farmerxential.agri.modules.roles.dto.request.AssignPermissionsRequest
import com.farmerxential.agri.modules.roles.dto.request.CreateModuleRequest
import com.farmerxential.agri.modules.roles.dto.request.CreatePermissionRequest
import com.farmerxential.agri.modules.roles.dto.request.CreateRoleRequest
import jakarta.validation.Valid
import kotlinx.coroutines.flow.toList
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
class RolesController(
    private val rolesService: RolesService,
    private val assignPermissionsToRoleUseCase: AssignPermissionsToRoleUseCase,
    private val getPermissionsForRoleUseCase: GetPermissionsForRoleUseCase
) : RolesApi {

    override suspend fun getAllRoles(): ApiResponse<List<AdminRoleResponse>> {
        return ApiResponse(success = true, message = "Roles retrieved", data = rolesService.getAllRolesWithPermissions())
    }

    override suspend fun createRole(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: CreateRoleRequest
    ): ApiResponse<Role> {
        val created = rolesService.createRole(tenantId, request.name, request.description)
        return ApiResponse(success = true, message = "Role created", data = created)
    }

    override suspend fun getRoleById(@PathVariable id: UUID): ApiResponse<Role> {
        val role = rolesService.getRoleById(id)
        return ApiResponse(success = true, message = "Role retrieved", data = role)
    }

    override suspend fun getPermissionsForRole(@PathVariable id: UUID): ApiResponse<List<Permission>> {
        return ApiResponse(success = true, message = "Role permissions retrieved", data = getPermissionsForRoleUseCase.execute(id).toList())
    }

    override suspend fun assignPermissions(
        @PathVariable id: UUID,
        @Valid @RequestBody request: AssignPermissionsRequest
    ): ApiResponse<Nothing> {
        assignPermissionsToRoleUseCase.execute(id, request.permissionIds)
        return ApiResponse(success = true, message = "Permissions assigned to role")
    }

    override suspend fun revokePermission(
        @PathVariable id: UUID,
        @PathVariable permissionId: UUID
    ): ApiResponse<Nothing> {
        rolesService.revokePermissionFromRole(id, permissionId)
        return ApiResponse(success = true, message = "Permission revoked from role")
    }

    override suspend fun getAllPermissions(): ApiResponse<List<Permission>> {
        return ApiResponse(success = true, message = "Permissions retrieved", data = rolesService.getAllPermissions().toList())
    }

    override suspend fun createPermission(@Valid @RequestBody request: CreatePermissionRequest): ApiResponse<Permission> {
        val created = rolesService.createPermission(request.name, request.description)
        return ApiResponse(success = true, message = "Permission created", data = created)
    }

    override suspend fun getModules(): ApiResponse<List<PlatformModule>> {
        return ApiResponse(success = true, message = "Modules retrieved", data = rolesService.getModules().toList())
    }

    override suspend fun createModule(
        @Valid @RequestBody request: CreateModuleRequest
    ): ApiResponse<PlatformModule> {
        val created = rolesService.createModule(request.name, request.description)
        return ApiResponse(success = true, message = "Module created", data = created)
    }
}
