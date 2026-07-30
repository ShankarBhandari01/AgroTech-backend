package com.farmerxential.agri.modules.tenant.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import com.farmerxential.agri.modules.tenant.dto.request.CreateTenantRequest
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import kotlinx.coroutines.flow.Flow
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.util.UUID

@Tag(name = "Tenants", description = "Platform tenant entity lookup and onboarding operations")
@RequestMapping("/tenants")
@PreAuthorize(Authz.SETTINGS_READ)
interface TenantApi {

    @Operation(summary = "Stream all registered platform tenants")
    @GetMapping
    suspend fun getAllTenants(): Flow<Tenant>

    @Operation(summary = "Onboard a new tenant platform entity")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createTenant(@RequestBody request: CreateTenantRequest): ApiResponse<Tenant>

    @Operation(summary = "Get tenant entity by ID")
    @GetMapping("/{id}")
    suspend fun getTenantById(@PathVariable id: UUID): ApiResponse<Tenant>
}
