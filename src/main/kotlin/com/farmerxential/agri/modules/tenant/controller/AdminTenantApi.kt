package com.farmerxential.agri.modules.tenant.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.enums.TenantStatus
import com.farmerxential.agri.core.enums.TenantType
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import com.farmerxential.agri.modules.tenant.domain.model.TenantSettings
import com.farmerxential.agri.modules.tenant.dto.request.*
import com.farmerxential.agri.modules.tenant.dto.response.TenantManageSummary
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.util.UUID

@Tag(name = "Admin Tenant Management", description = "Tenant settings, tenant management CRUD, and organization administration")
@RequestMapping("/admin-dashboard")
@PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
interface AdminTenantApi {

    @Operation(summary = "Get tenant settings")
    @GetMapping("/settings")
    suspend fun getSettings(@CurrentTenant tenantId: String): ApiResponse<TenantSettings>

    @Operation(summary = "Update tenant settings")
    @PatchMapping("/settings")
    suspend fun updateSettings(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: UpdateTenantSettingsRequest
    ): ApiResponse<TenantSettings>

    @Operation(summary = "Get list of all tenants for dropdowns")
    @GetMapping("/tenants")
    suspend fun getTenants(): ApiResponse<List<Tenant>>

    @Operation(summary = "Get paginated tenant management list with filters")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','OWNER')")
    @GetMapping("/tenants-manage")
    suspend fun getTenantsManage(
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "10") limit: Int,
        @RequestParam(required = false) search: String?,
        @RequestParam(required = false) status: TenantStatus?,
        @RequestParam(required = false) type: TenantType?
    ): ApiResponse<PagedResponse<TenantManageSummary>>

    @Operation(summary = "Get tenant management details by ID")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','OWNER')")
    @GetMapping("/tenants-manage/{id}")
    suspend fun getTenantManageById(@PathVariable id: UUID): ApiResponse<TenantManageSummary>

    @Operation(summary = "Create a new tenant organization")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','OWNER')")
    @PostMapping("/tenants-manage")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createTenantManage(@Valid @RequestBody request: CreateTenantManageRequest): ApiResponse<Tenant>

    @Operation(summary = "Update tenant organization")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','OWNER')")
    @PatchMapping("/tenants-manage/{id}")
    suspend fun updateTenantManage(
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateTenantManageRequest
    ): ApiResponse<Tenant>

    @Operation(summary = "Update tenant status (active/suspended)")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','OWNER')")
    @PatchMapping("/tenants-manage/{id}/status")
    suspend fun updateTenantManageStatus(
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateTenantStatusRequest
    ): ApiResponse<Tenant>

    @Operation(summary = "Delete tenant organization")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','OWNER')")
    @DeleteMapping("/tenants-manage/{id}")
    suspend fun deleteTenantManage(@PathVariable id: UUID): ApiResponse<Nothing>
}
