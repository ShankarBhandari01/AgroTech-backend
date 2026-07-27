package com.farmerxential.agri.modules.tenant.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import com.farmerxential.agri.modules.tenant.dto.request.CreateTenantRequest
import com.farmerxential.agri.modules.tenant.domain.usecase.TenantService
import jakarta.validation.Valid
import kotlinx.coroutines.flow.Flow
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
@RequestMapping("/tenants")
class TenantController(
    private val tenantService: TenantService
) {

    @GetMapping
    suspend fun getAllTenants(): Flow<Tenant> {
        return tenantService.getAllTenants()
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createTenant(@RequestBody request: CreateTenantRequest): ApiResponse<Tenant> {
        val created = tenantService.createTenant(request)
        return ApiResponse(
            success = true,
            message = "Tenant created successfully",
            data = created
        )
    }

    @GetMapping("/{id}")
    suspend fun getTenantById(@PathVariable id: UUID): ApiResponse<Tenant> {
        val tenant = tenantService.getTenantById(id)
        return ApiResponse(
            success = true,
            message = "Tenant retrieved",
            data = tenant
        )
    }
}
