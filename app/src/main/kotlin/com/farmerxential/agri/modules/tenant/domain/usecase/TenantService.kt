package com.farmerxential.agri.modules.tenant.domain.usecase

import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import com.farmerxential.agri.modules.tenant.dto.request.CreateTenantRequest
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface TenantService {
    fun getAllTenants(): Flow<Tenant>
    suspend fun createTenant(request: CreateTenantRequest): Tenant
    suspend fun getTenantById(id: UUID): Tenant
}
