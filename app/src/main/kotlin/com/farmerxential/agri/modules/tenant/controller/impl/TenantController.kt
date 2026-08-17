package com.farmerxential.agri.modules.tenant.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.tenant.controller.TenantApi
import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import com.farmerxential.agri.modules.tenant.domain.usecase.TenantService
import com.farmerxential.agri.modules.tenant.dto.request.CreateTenantRequest
import kotlinx.coroutines.flow.Flow
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
class TenantController(
    private val tenantService: TenantService
) : TenantApi {

    override suspend fun getAllTenants(): Flow<Tenant> {
        return tenantService.getAllTenants()
    }

    override suspend fun createTenant(@RequestBody request: CreateTenantRequest): ApiResponse<Tenant> {
        val created = tenantService.createTenant(request)
        return ApiResponse(
            success = true,
            message = "Tenant created successfully",
            data = created
        )
    }

    override suspend fun getTenantById(@PathVariable id: UUID): ApiResponse<Tenant> {
        val tenant = tenantService.getTenantById(id)
        return ApiResponse(
            success = true,
            message = "Tenant retrieved",
            data = tenant
        )
    }
}
