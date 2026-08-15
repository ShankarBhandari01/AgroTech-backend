package com.farmerxential.agri.modules.auth.domain.usecase

import com.farmerxential.agri.modules.auth.data.repository.ReferenceCounterRepository
import com.farmerxential.agri.modules.auth.domain.model.UserPopulation
import com.farmerxential.agri.contracts.tenant.TenantDirectory
import org.springframework.stereotype.Service
import java.util.UUID

/**
 * Turns (tenant, roles) into a memorable reference number "<tenants.code>-<FRM|STF>-<seq>", or null
 * for guests. Called inside the registration transaction so the counter allocation commits/rolls back
 * with the user insert.
 */
@Service
class ReferenceNumberService(
    private val counters: ReferenceCounterRepository,
    private val tenants: TenantDirectory
) {
    suspend fun generate(tenantId: UUID, roleNames: Collection<String>): String? {
        val population = UserPopulation.fromRoles(roleNames) ?: return null
        val code = tenants.findTenant(tenantId)?.code ?: return null
        val seq = counters.allocateNext(tenantId, population.name)
        return "$code-${population.prefix}-${seq.toString().padStart(6, '0')}"
    }
}
