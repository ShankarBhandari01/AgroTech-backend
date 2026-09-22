package com.farmerxential.agri.modules.alerts.data.repository

import com.farmerxential.agri.contracts.alerts.AlertBrief
import com.farmerxential.agri.contracts.alerts.AlertReader
import com.farmerxential.agri.modules.alerts.domain.model.Alert
import com.farmerxential.agri.modules.alerts.domain.port.AlertRepositoryPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class AlertReaderAdapter(private val alerts: AlertRepositoryPort) : AlertReader {
    override fun findActiveForTenant(tenantId: UUID): Flow<AlertBrief> =
        alerts.findActiveForTenant(tenantId).map { it.brief() }

    override fun findAllForTenant(tenantId: UUID): Flow<AlertBrief> =
        alerts.findAllForTenant(tenantId).map { it.brief() }

    private fun Alert.brief() = AlertBrief(
        id, regionId, regionName, level, type, title, description,
        affectedFarmers, affectedHectares, crop, issuedAt, expiresAt, status, assignedTo, riskScore,
    )
}
