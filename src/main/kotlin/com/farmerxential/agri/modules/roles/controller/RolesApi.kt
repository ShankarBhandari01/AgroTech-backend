package com.farmerxential.agri.modules.roles.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.roles.domain.model.Permission
import com.farmerxential.agri.modules.roles.domain.model.PlatformModule
import com.farmerxential.agri.modules.roles.domain.model.Role
import com.farmerxential.agri.modules.roles.dto.request.AssignPermissionsRequest
import com.farmerxential.agri.modules.roles.dto.request.CreateModuleRequest
import com.farmerxential.agri.modules.roles.dto.request.CreatePermissionRequest
import com.farmerxential.agri.modules.roles.dto.request.CreateRoleRequest
import com.farmerxential.agri.modules.roles.dto.response.AdminRoleResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.util.UUID

@Tag(name = "Roles & Permissions", description = "RBAC role creation, permission mapping, and module management operations")
@RequestMapping("/admin-dashboard")
@PreAuthorize(Authz.ROLES_READ)
interface RolesApi {

    @Operation(summary = "Get all system roles with their assigned permissions")
    @GetMapping("/roles")
    suspend fun getAllRoles(): ApiResponse<List<AdminRoleResponse>>

    @Operation(summary = "Create a new role")
    @PostMapping("/roles")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createRole(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: CreateRoleRequest
    ): ApiResponse<Role>

    @Operation(summary = "Get role by ID")
    @GetMapping("/roles/{id}")
    suspend fun getRoleById(@PathVariable id: UUID): ApiResponse<Role>

    @Operation(summary = "Get permissions assigned to role")
    @GetMapping("/roles/{id}/permissions")
    suspend fun getPermissionsForRole(@PathVariable id: UUID): ApiResponse<List<Permission>>

    @Operation(summary = "Assign permissions to role")
    @PostMapping("/roles/{id}/permissions")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun assignPermissions(
        @PathVariable id: UUID,
        @Valid @RequestBody request: AssignPermissionsRequest
    ): ApiResponse<Nothing>

    @Operation(summary = "Revoke permission from role")
    @DeleteMapping("/roles/{id}/permissions/{permissionId}")
    suspend fun revokePermission(
        @PathVariable id: UUID,
        @PathVariable permissionId: UUID
    ): ApiResponse<Nothing>

    @Operation(summary = "Get all available permissions")
    @GetMapping("/permissions")
    suspend fun getAllPermissions(): ApiResponse<List<Permission>>

    @Operation(summary = "Create a new permission")
    @PostMapping("/permissions")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createPermission(@Valid @RequestBody request: CreatePermissionRequest): ApiResponse<Permission>

    @Operation(summary = "Get platform modules")
    @GetMapping("/modules")
    suspend fun getModules(): ApiResponse<List<PlatformModule>>

    @Operation(summary = "Create a platform module")
    @PostMapping("/modules")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createModule(
        @Valid @RequestBody request: CreateModuleRequest
    ): ApiResponse<PlatformModule>
}
