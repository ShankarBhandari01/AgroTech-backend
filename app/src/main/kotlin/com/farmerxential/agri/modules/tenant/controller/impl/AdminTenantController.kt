package com.farmerxential.agri.modules.tenant.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.contracts.tenant.TenantStatus
import com.farmerxential.agri.contracts.tenant.TenantType
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.tenant.controller.AdminTenantApi
import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import com.farmerxential.agri.modules.tenant.domain.model.TenantSettings
import com.farmerxential.agri.modules.tenant.domain.usecase.TenantManagementService
import com.farmerxential.agri.modules.tenant.domain.usecase.TenantService
import com.farmerxential.agri.modules.tenant.domain.usecase.TenantSettingsService
import com.farmerxential.agri.modules.tenant.dto.request.*
import com.farmerxential.agri.modules.tenant.dto.response.TenantManageSummary
import jakarta.validation.Valid
import kotlinx.coroutines.flow.toList
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
class AdminTenantController(
    private val tenantService: TenantService,
    private val tenantSettingsService: TenantSettingsService,
    private val tenantManagementService: TenantManagementService
) : AdminTenantApi {

    override suspend fun getSettings(@CurrentTenant tenantId: String): ApiResponse<TenantSettings> {
        val settings = tenantSettingsService.getSettings(tenantId)
        return ApiResponse(success = true, message = "Tenant settings retrieved", data = settings)
    }

    override suspend fun updateSettings(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: UpdateTenantSettingsRequest
    ): ApiResponse<TenantSettings> {
        val updated = tenantSettingsService.updateSettings(tenantId, request)
        return ApiResponse(success = true, message = "Tenant settings updated successfully", data = updated)
    }

    override suspend fun getTenants(): ApiResponse<List<Tenant>> {
        val list = tenantService.getAllTenants().toList()
        return ApiResponse(success = true, message = "Tenants fetched successfully.", data = list)
    }

    override suspend fun getTenantsManage(
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "10") limit: Int,
        @RequestParam(required = false) search: String?,
        @RequestParam(required = false) status: TenantStatus?,
        @RequestParam(required = false) type: TenantType?
    ): ApiResponse<PagedResponse<TenantManageSummary>> {
        val result = tenantManagementService.listTenants(page, limit, search, status, type)
        return ApiResponse(success = true, message = "Tenants fetched successfully.", data = result)
    }

    override suspend fun getTenantManageById(@PathVariable id: UUID): ApiResponse<TenantManageSummary> {
        val tenant = tenantManagementService.getTenantById(id)
        return ApiResponse(success = true, message = "Tenant details fetched successfully.", data = tenant)
    }

    override suspend fun createTenantManage(@Valid @RequestBody request: CreateTenantManageRequest): ApiResponse<Tenant> {
        val tenant = tenantManagementService.createTenant(request)
        return ApiResponse(success = true, message = "Tenant created successfully.", data = tenant)
    }

    override suspend fun updateTenantManage(
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateTenantManageRequest
    ): ApiResponse<Tenant> {
        val tenant = tenantManagementService.updateTenant(id, request)
        return ApiResponse(success = true, message = "Tenant updated successfully.", data = tenant)
    }

    override suspend fun updateTenantManageStatus(
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateTenantStatusRequest
    ): ApiResponse<Tenant> {
        val tenant = tenantManagementService.updateTenantStatus(id, request.status)
        return ApiResponse(success = true, message = "Tenant status updated to ${request.status}.", data = tenant)
    }

    override suspend fun deleteTenantManage(@PathVariable id: UUID): ApiResponse<Nothing> {
        tenantManagementService.deleteTenant(id)
        return ApiResponse(success = true, message = "Tenant deleted successfully.")
    }
}
