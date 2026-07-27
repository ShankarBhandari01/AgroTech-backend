package com.farmerxential.agri.modules.tenant.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.enums.TenantStatus
import com.farmerxential.agri.core.enums.TenantType
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import com.farmerxential.agri.modules.tenant.domain.model.TenantSettings
import com.farmerxential.agri.modules.tenant.dto.request.CreateTenantManageRequest
import com.farmerxential.agri.modules.tenant.dto.request.UpdateTenantManageRequest
import com.farmerxential.agri.modules.tenant.dto.request.UpdateTenantSettingsRequest
import com.farmerxential.agri.modules.tenant.dto.request.UpdateTenantStatusRequest
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.tenant.dto.response.TenantManageSummary
import com.farmerxential.agri.modules.tenant.domain.usecase.TenantManagementService
import com.farmerxential.agri.modules.tenant.domain.usecase.TenantService
import com.farmerxential.agri.modules.tenant.domain.usecase.TenantSettingsService
import jakarta.validation.Valid
import kotlinx.coroutines.flow.toList
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.util.UUID

/**
 * Admin-dashboard-facing tenant endpoints — settings, the simple tenant lookup list, and the
 * SUPER_ADMIN/OWNER tenant-manage CRUD. Split out of the former DashboardController (which had
 * grown to own dashboard widgets, tenants, regions, specialties, crops, audit logs, and reports
 * all in one class) — these are all genuinely tenant concerns, so they live in the tenant module
 * instead. URL paths are unchanged from before the split (still under /admin-dashboard) so no
 * frontend changes are needed.
 */
@RestController
@RequestMapping("/admin-dashboard")
@PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
class AdminTenantController(
    private val tenantService: TenantService,
    private val tenantSettingsService: TenantSettingsService,
    private val tenantManagementService: TenantManagementService
) {

    @GetMapping("/settings")
    suspend fun getSettings(@CurrentTenant tenantId: String): ApiResponse<TenantSettings> {
        val settings = tenantSettingsService.getSettings(tenantId)
        return ApiResponse(success = true, message = "Tenant settings retrieved", data = settings)
    }

    @PatchMapping("/settings")
    suspend fun updateSettings(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: UpdateTenantSettingsRequest
    ): ApiResponse<TenantSettings> {
        val updated = tenantSettingsService.updateSettings(tenantId, request)
        return ApiResponse(success = true, message = "Tenant settings updated successfully", data = updated)
    }

    @GetMapping("/tenants")
    suspend fun getTenants(): ApiResponse<List<Tenant>> {
        val list = tenantService.getAllTenants().toList()
        return ApiResponse(success = true, message = "Tenants fetched successfully.", data = list)
    }

    @PreAuthorize("hasAnyRole('SUPER_ADMIN','OWNER')")
    @GetMapping("/tenants-manage")
    suspend fun getTenantsManage(
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "10") limit: Int,
        @RequestParam(required = false) search: String?,
        @RequestParam(required = false) status: TenantStatus?,
        @RequestParam(required = false) type: TenantType?
    ): ApiResponse<PagedResponse<TenantManageSummary>> {
        val result = tenantManagementService.listTenants(page, limit, search, status, type)
        return ApiResponse(success = true, message = "Tenants fetched successfully.", data = result)
    }

    @PreAuthorize("hasAnyRole('SUPER_ADMIN','OWNER')")
    @GetMapping("/tenants-manage/{id}")
    suspend fun getTenantManageById(@PathVariable id: UUID): ApiResponse<TenantManageSummary> {
        val tenant = tenantManagementService.getTenantById(id)
        return ApiResponse(success = true, message = "Tenant details fetched successfully.", data = tenant)
    }

    @PreAuthorize("hasAnyRole('SUPER_ADMIN','OWNER')")
    @PostMapping("/tenants-manage")
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createTenantManage(@Valid @RequestBody request: CreateTenantManageRequest): ApiResponse<Tenant> {
        val tenant = tenantManagementService.createTenant(request)
        return ApiResponse(success = true, message = "Tenant created successfully.", data = tenant)
    }

    @PreAuthorize("hasAnyRole('SUPER_ADMIN','OWNER')")
    @PatchMapping("/tenants-manage/{id}")
    suspend fun updateTenantManage(
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateTenantManageRequest
    ): ApiResponse<Tenant> {
        val tenant = tenantManagementService.updateTenant(id, request)
        return ApiResponse(success = true, message = "Tenant updated successfully.", data = tenant)
    }

    @PreAuthorize("hasAnyRole('SUPER_ADMIN','OWNER')")
    @PatchMapping("/tenants-manage/{id}/status")
    suspend fun updateTenantManageStatus(
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateTenantStatusRequest
    ): ApiResponse<Tenant> {
        val tenant = tenantManagementService.updateTenantStatus(id, request.status)
        return ApiResponse(success = true, message = "Tenant status updated to ${request.status}.", data = tenant)
    }

    @PreAuthorize("hasAnyRole('SUPER_ADMIN','OWNER')")
    @DeleteMapping("/tenants-manage/{id}")
    suspend fun deleteTenantManage(@PathVariable id: UUID): ApiResponse<Nothing> {
        tenantManagementService.deleteTenant(id)
        return ApiResponse(success = true, message = "Tenant deleted successfully.")
    }
}
