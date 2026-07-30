package com.farmerxential.agri.modules.alerts.domain.usecase

import com.farmerxential.agri.modules.alerts.domain.model.Alert
import com.farmerxential.agri.modules.alerts.dto.CreateAlertRequest
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface AlertService {
    suspend fun getActiveAlerts(tenantId: String): Flow<Alert>
    suspend fun getAllAlerts(tenantId: String): Flow<Alert>
    suspend fun getAlertById(tenantId: String, id: UUID): Alert
    suspend fun createAlert(tenantId: String, request: CreateAlertRequest): Alert
    suspend fun updateAlertStatus(tenantId: String, id: UUID, status: String): Alert
    suspend fun deleteAlert(tenantId: String, id: UUID): Boolean
}
