package com.farmerxential.agri.modules.alerts.domain.usecase.impl

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.alerts.domain.model.Alert
import com.farmerxential.agri.modules.alerts.domain.port.AlertRepositoryPort
import com.farmerxential.agri.modules.alerts.domain.usecase.AlertService
import com.farmerxential.agri.modules.alerts.dto.CreateAlertRequest
import kotlinx.coroutines.flow.Flow
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException
import java.time.LocalDateTime
import java.util.UUID

@Service
class AlertServiceImpl(
    private val alertRepository: AlertRepositoryPort,
    private val tenantResolver: TenantResolver
) : AlertService {
    private val logger = LoggerFactory.getLogger(AlertServiceImpl::class.java)

    override suspend fun getActiveAlerts(tenantId: String): Flow<Alert> {
        val tid = resolveTenant(tenantId)
        return alertRepository.findActiveForTenant(tid)
    }

    override suspend fun getAllAlerts(tenantId: String): Flow<Alert> {
        val tid = resolveTenant(tenantId)
        return alertRepository.findAllForTenant(tid)
    }

    override suspend fun getAlertById(tenantId: String, id: UUID): Alert {
        val tid = resolveTenant(tenantId)
        return alertRepository.findByIdAndTenantId(id, tid)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Alert $id not found for tenant $tenantId")
    }

    override suspend fun createAlert(tenantId: String, request: CreateAlertRequest): Alert {
        val tid = resolveTenant(tenantId)
        val alert = Alert(
            id = UUID.randomUUID(),
            regionId = request.regionId,
            regionName = null,
            level = request.level.lowercase(),
            type = request.type,
            title = request.title,
            description = request.description,
            affectedFarmers = request.affectedFarmers,
            affectedHectares = request.affectedHectares,
            crop = request.crop,
            issuedAt = LocalDateTime.now(),
            expiresAt = request.expiresAt?.let { LocalDateTime.parse(it) },
            status = "active",
            assignedTo = request.assignedTo,
            riskScore = request.riskScore
        )
        val created = alertRepository.save(tid, alert)
        logger.info("Created alert ${created.id} for tenant $tid type=${created.type}")
        return created
    }

    override suspend fun updateAlertStatus(tenantId: String, id: UUID, status: String): Alert {
        val tid = resolveTenant(tenantId)
        return alertRepository.updateStatus(id, tid, status.lowercase())
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Alert $id not found for tenant $tenantId")
    }

    override suspend fun deleteAlert(tenantId: String, id: UUID): Boolean {
        val tid = resolveTenant(tenantId)
        val deleted = alertRepository.delete(id, tid)
        if (!deleted) throw ResponseStatusException(HttpStatus.NOT_FOUND, "Alert $id not found for tenant $tenantId")
        return true
    }

    private suspend fun resolveTenant(tenantIdOrSlug: String): UUID {
        return tenantResolver.resolve(tenantIdOrSlug)
            ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid tenant: $tenantIdOrSlug")
    }
}
