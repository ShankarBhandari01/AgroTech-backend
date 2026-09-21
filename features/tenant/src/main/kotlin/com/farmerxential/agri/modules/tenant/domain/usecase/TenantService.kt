package com.farmerxential.agri.modules.tenant.domain.usecase

import com.farmerxential.agri.contracts.tenant.TenantStatus
import com.farmerxential.agri.contracts.tenant.TenantType
import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import com.farmerxential.agri.modules.tenant.dto.request.CreateTenantRequest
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

    /**
     * Bring an organisation into existence. One method, because there is one answer to "what does
     * it take": allocate a code, insert the row, seed the role set. The last time that sequence
     * existed twice, one copy lost the role seeding and quietly produced organisations nobody could
     * ever be added to.
     *
     * [origin] is the whole of the difference between the two ways in. It is not a style flag —
     * three things follow from it (the status the organisation lands in, whether a caller-supplied
     * code is honoured, and how much a slug clash is allowed to reveal), and they must agree. Passed
     * as three separate arguments they could disagree; passed as one fact about who is asking, they
     * cannot.
     */
    suspend fun createTenant(request: CreateTenantRequest, origin: TenantOrigin = TenantOrigin.PROVISIONED): Tenant

    suspend fun updateTenant(id: UUID, request: UpdateTenantManageRequest): Tenant
    suspend fun updateTenantStatus(id: UUID, status: TenantStatus): Tenant
    suspend fun deleteTenant(id: UUID)
}
