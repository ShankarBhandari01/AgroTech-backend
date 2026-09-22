package com.farmerxential.agri.modules.users.data.repository

import com.farmerxential.agri.contracts.tenant.TenantPurgeParticipant
import com.farmerxential.agri.modules.users.domain.port.UserRepositoryPort
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class UserTenantPurge(private val userRepository: UserRepositoryPort) : TenantPurgeParticipant {
    override val order = TenantPurgeParticipant.USERS
    override suspend fun purge(tenantId: UUID) = userRepository.deleteAllByTenantId(tenantId)
}
