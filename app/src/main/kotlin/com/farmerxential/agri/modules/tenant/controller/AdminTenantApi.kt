package com.farmerxential.agri.modules.tenant.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.contracts.tenant.TenantStatus
import com.farmerxential.agri.contracts.tenant.TenantType
import com.farmerxential.agri.core.security.Authz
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

    // Permission-driven, not the class-level hasAnyRole('ADMIN','SUPER_ADMIN'), which excluded
    // OWNER — and a newly created organisation's ONLY user is its owner, so nobody in a fresh
    // tenant could open their own settings at all. Authz.SETTINGS_* gates on the settings
    // permission the seeded OWNER role already holds.
    @Operation(summary = "Get tenant settings")
    @PreAuthorize(Authz.SETTINGS_READ)
    @GetMapping("/settings")
    suspend fun getSettings(@CurrentTenant tenantId: String): ApiResponse<TenantSettings>

    @Operation(summary = "Update tenant settings")
    @PreAuthorize(Authz.SETTINGS_MANAGE)
    @PatchMapping("/settings")
    suspend fun updateSettings(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: UpdateTenantSettingsRequest
    ): ApiResponse<TenantSettings>

    @Operation(summary = "Get list of all tenants for dropdowns")
    @GetMapping("/tenants")
    suspend fun getTenants(): ApiResponse<List<Tenant>>

    @Operation(summary = "Get paginated tenant management list with filters")
    @PreAuthorize(Authz.PLATFORM_OWNER)
    @GetMapping("/tenants-manage")
    suspend fun getTenantsManage(
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "10") limit: Int,
        @RequestParam(required = false) search: String?,
        @RequestParam(required = false) status: TenantStatus?,
        @RequestParam(required = false) type: TenantType?
    ): ApiResponse<PagedResponse<TenantManageSummary>>

    @Operation(summary = "Get tenant management details by ID")
    @PreAuthorize(Authz.PLATFORM_OWNER)
    @GetMapping("/tenants-manage/{id}")
    suspend fun getTenantManageById(@PathVariable id: UUID): ApiResponse<TenantManageSummary>

    @Operation(summary = "Create a new tenant organization")
    @PreAuthorize(Authz.PLATFORM_OWNER)
    @PostMapping("/tenants-manage")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createTenantManage(@Valid @RequestBody request: CreateTenantManageRequest): ApiResponse<Tenant>

    @Operation(summary = "Update tenant organization")
    @PreAuthorize(Authz.PLATFORM_OWNER)
    @PatchMapping("/tenants-manage/{id}")
    suspend fun updateTenantManage(
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateTenantManageRequest
    ): ApiResponse<Tenant>

    @Operation(summary = "Update tenant status (active/suspended)")
    @PreAuthorize(Authz.PLATFORM_OWNER)
    @PatchMapping("/tenants-manage/{id}/status")
    suspend fun updateTenantManageStatus(
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateTenantStatusRequest
    ): ApiResponse<Tenant>

    @Operation(summary = "Delete tenant organization")
    @PreAuthorize(Authz.PLATFORM_OWNER)
    @DeleteMapping("/tenants-manage/{id}")
    suspend fun deleteTenantManage(@PathVariable id: UUID): ApiResponse<Nothing>
}
