package com.farmerxential.agri.modules.roles.data.repository

import com.farmerxential.agri.contracts.tenant.TenantPurgeParticipant
import com.farmerxential.agri.modules.roles.domain.port.RoleRepositoryPort
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class RoleTenantPurge(private val roleRepository: RoleRepositoryPort) : TenantPurgeParticipant {
    override val order = TenantPurgeParticipant.ROLES
    override suspend fun purge(tenantId: UUID) = roleRepository.deleteAllByTenantId(tenantId)
}
