package com.farmerxential.agri.modules.alerts.data.repository

import com.farmerxential.agri.modules.alerts.domain.model.Alert
import com.farmerxential.agri.modules.alerts.domain.port.AlertRepositoryPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class AlertRepositoryAdapter(
    private val repository: AlertR2dbcRepository
) : AlertRepositoryPort {

    override fun findActiveForTenant(tenantId: UUID): Flow<Alert> =
        repository.findActiveForTenant(tenantId).map { it.toDomain() }

    override fun findAllForTenant(tenantId: UUID): Flow<Alert> =
        repository.findAllForTenant(tenantId).map { it.toDomain() }

    override suspend fun findByIdAndTenantId(id: UUID, tenantId: UUID): Alert? =
        repository.findByIdAndTenantId(id, tenantId)?.toDomain()

    override suspend fun save(tenantId: UUID, alert: Alert): Alert {
        val entity = com.farmerxential.agri.modules.alerts.data.entity.AlertEntity(
            id = if (alert.id == UUID(0, 0)) null else alert.id,
            tenantId = tenantId,
            regionId = alert.regionId,
            level = alert.level,
            type = alert.type,
            title = alert.title,
            description = alert.description,
            affectedFarmers = alert.affectedFarmers,
            affectedHectares = alert.affectedHectares,
            crop = alert.crop,
            issuedAt = alert.issuedAt,
            expiresAt = alert.expiresAt,
            status = alert.status,
            assignedTo = alert.assignedTo,
            riskScore = alert.riskScore
        )
        val saved = repository.save(entity)
        return findByIdAndTenantId(saved.id!!, tenantId) ?: alert.copy(id = saved.id)
    }

    override suspend fun updateStatus(id: UUID, tenantId: UUID, status: String): Alert? {
        val existingRow = repository.findByIdAndTenantId(id, tenantId) ?: return null
        val entity = repository.findById(id) ?: return null
        val updatedEntity = entity.copy(
            status = status,
            updatedAt = java.time.LocalDateTime.now()
        )
        repository.save(updatedEntity)
        return findByIdAndTenantId(id, tenantId)
    }

    override suspend fun delete(id: UUID, tenantId: UUID): Boolean {
        val existing = repository.findByIdAndTenantId(id, tenantId) ?: return false
        repository.deleteById(id)
        return true
    }

    private fun AlertRegionRow.toDomain() = Alert(
        id = id,
        regionId = regionId,
        regionName = regionName,
        level = level,
        type = type,
        title = title,
        description = description,
        affectedFarmers = affectedFarmers,
        affectedHectares = affectedHectares,
        crop = crop,
        issuedAt = issuedAt,
        expiresAt = expiresAt,
        status = status,
        assignedTo = assignedTo,
        riskScore = riskScore
    )
}
