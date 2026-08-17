package com.farmerxential.agri.modules.tenant.domain.usecase

import com.farmerxential.agri.contracts.tenant.TenantStatus
import com.farmerxential.agri.contracts.tenant.TenantType
import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import com.farmerxential.agri.modules.tenant.dto.request.CreateTenantManageRequest
import com.farmerxential.agri.modules.tenant.dto.request.UpdateTenantManageRequest
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.tenant.dto.response.TenantManageSummary
import java.util.UUID

interface TenantManagementService {
    suspend fun listTenants(page: Int, limit: Int, search: String?, status: TenantStatus?, type: TenantType?): PagedResponse<TenantManageSummary>
    suspend fun getTenantById(id: UUID): TenantManageSummary
    suspend fun createTenant(request: CreateTenantManageRequest): Tenant

    /** Public organisation sign-up — creates the tenant PENDING approval. */
    suspend fun signupTenant(name: String, type: TenantType, email: String? = null, location: String? = null): Tenant
    suspend fun updateTenant(id: UUID, request: UpdateTenantManageRequest): Tenant
    suspend fun updateTenantStatus(id: UUID, status: TenantStatus): Tenant
    suspend fun deleteTenant(id: UUID)
}
