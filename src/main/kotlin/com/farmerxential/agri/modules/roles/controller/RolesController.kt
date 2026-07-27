package com.farmerxential.agri.modules.roles.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.roles.domain.model.PlatformModule
import com.farmerxential.agri.modules.roles.domain.model.Permission
import com.farmerxential.agri.modules.roles.domain.model.Role
import com.farmerxential.agri.modules.auth.usecases.AssignPermissionsToRoleUseCase
import com.farmerxential.agri.modules.auth.usecases.GetPermissionsForRoleUseCase
import com.farmerxential.agri.modules.roles.dto.request.AssignPermissionsRequest
import com.farmerxential.agri.modules.roles.dto.request.CreateModuleRequest
import com.farmerxential.agri.modules.roles.dto.request.CreatePermissionRequest
import com.farmerxential.agri.modules.roles.dto.request.CreateRoleRequest
import com.farmerxential.agri.modules.roles.domain.usecase.RolesService
import jakarta.validation.Valid
import kotlinx.coroutines.flow.Flow
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.util.UUID

// Mirrors Nest's RolesController: mounted at /admin-dashboard (not a bare /roles) and gated
// ADMIN-or-SUPER_ADMIN on every route — previously only 2 of 8 routes here had any @PreAuthorize
// at all, leaving role/permission/module management wide open (exchange-level security is
// permitAll by design; method security is the only gate — see SecurityConfig's own comment).
@RestController
@RequestMapping("/admin-dashboard")
@PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
class RolesController(
    private val rolesService: RolesService,
    private val assignPermissionsToRoleUseCase: AssignPermissionsToRoleUseCase,
    private val getPermissionsForRoleUseCase: GetPermissionsForRoleUseCase
) {

    @GetMapping("/roles")
    suspend fun getAllRoles(): Flow<Role> {
        return rolesService.getAllRoles()
    }

    @PostMapping("/roles")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createRole(@Valid @RequestBody request: CreateRoleRequest): ApiResponse<Role> {
        val created = rolesService.createRole(request.name, request.description)
        return ApiResponse(success = true, message = "Role created", data = created)
    }

    @GetMapping("/roles/{id}")
    suspend fun getRoleById(@PathVariable id: UUID): ApiResponse<Role> {
        val role = rolesService.getRoleById(id)
        return ApiResponse(success = true, message = "Role retrieved", data = role)
    }

    @GetMapping("/roles/{id}/permissions")
    suspend fun getPermissionsForRole(@PathVariable id: UUID): Flow<Permission> {
        return getPermissionsForRoleUseCase.execute(id)
    }

    @PostMapping("/roles/{id}/permissions")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun assignPermissions(
        @PathVariable id: UUID,
        @Valid @RequestBody request: AssignPermissionsRequest
    ): ApiResponse<Nothing> {
        assignPermissionsToRoleUseCase.execute(id, request.permissionIds)
        return ApiResponse(success = true, message = "Permissions assigned to role")
    }

    @DeleteMapping("/roles/{id}/permissions/{permissionId}")
    suspend fun revokePermission(
        @PathVariable id: UUID,
        @PathVariable permissionId: UUID
    ): ApiResponse<Nothing> {
        rolesService.revokePermissionFromRole(id, permissionId)
        return ApiResponse(success = true, message = "Permission revoked from role")
    }

    @GetMapping("/permissions")
    suspend fun getAllPermissions(): Flow<Permission> {
        return rolesService.getAllPermissions()
    }

    @PostMapping("/permissions")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createPermission(@Valid @RequestBody request: CreatePermissionRequest): ApiResponse<Permission> {
        val created = rolesService.createPermission(request.name, request.description)
        return ApiResponse(success = true, message = "Permission created", data = created)
    }

    @GetMapping("/modules")
    suspend fun getModules(): Flow<PlatformModule> {
        return rolesService.getModules()
    }

    @PostMapping("/modules")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createModule(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: CreateModuleRequest
    ): ApiResponse<PlatformModule> {
        val created = rolesService.createModule(request.name, request.description, tenantId)
        return ApiResponse(success = true, message = "Module created", data = created)
    }
}
