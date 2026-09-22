package com.farmerxential.agri.modules.audit.data

import com.farmerxential.agri.contracts.tenant.TenantPurgeParticipant
import com.farmerxential.agri.modules.audit.domain.port.AuditLogRepositoryPort
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class AuditTenantPurge(private val auditLogRepository: AuditLogRepositoryPort) : TenantPurgeParticipant {
    override val order = TenantPurgeParticipant.ACTIVITY_LOGS
    override suspend fun purge(tenantId: UUID) = auditLogRepository.deleteAllByTenantId(tenantId)
}
