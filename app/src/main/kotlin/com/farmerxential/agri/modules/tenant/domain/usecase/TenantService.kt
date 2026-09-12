package com.farmerxential.agri.modules.tenant.domain.usecase

import com.farmerxential.agri.contracts.tenant.TenantStatus
import com.farmerxential.agri.contracts.tenant.TenantType
import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import com.farmerxential.agri.modules.tenant.dto.request.CreateTenantManageRequest
import com.farmerxential.agri.modules.tenant.dto.request.UpdateTenantManageRequest
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.tenant.dto.response.TenantManageSummary
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/**
 * Everything that happens to an organisation as a whole: listing, creating, renaming, suspending,
 * deleting.
 *
 * This was two interfaces — a `TenantService` for "lookup and onboarding" and a
 * `TenantManagementService` for the admin console — each with its own create path. The split did
 * not hold a line: both created tenants, from two different request DTOs, through two copies of the
 * same logic, and the weaker of the two was reachable with a weaker guard. Creating an organisation
 * is one operation, so there is one method for it.
 */
interface TenantService {
    /** Every tenant, unpaged — the admin console's organisation dropdown. */
    fun getAllTenants(): Flow<Tenant>

    suspend fun listTenants(page: Int, limit: Int, search: String?, status: TenantStatus?, type: TenantType?): PagedResponse<TenantManageSummary>
    suspend fun getTenantById(id: UUID): TenantManageSummary
    suspend fun createTenant(request: CreateTenantManageRequest): Tenant

    /** Public organisation sign-up — creates the tenant PENDING approval. */
    suspend fun signupTenant(name: String, type: TenantType, email: String? = null, location: String? = null): Tenant
    suspend fun updateTenant(id: UUID, request: UpdateTenantManageRequest): Tenant
    suspend fun updateTenantStatus(id: UUID, status: TenantStatus): Tenant
    suspend fun deleteTenant(id: UUID)
}
