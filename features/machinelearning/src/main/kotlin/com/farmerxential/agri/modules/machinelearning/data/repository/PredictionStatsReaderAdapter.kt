package com.farmerxential.agri.modules.machinelearning.data.repository

import com.farmerxential.agri.contracts.prediction.PredictionStatsReader
import com.farmerxential.agri.modules.machinelearning.domain.port.FarmerPredictionRepositoryPort
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class PredictionStatsReaderAdapter(
    private val predictions: FarmerPredictionRepositoryPort,
) : PredictionStatsReader {
    override suspend fun averageConfidenceByTenant(tenantId: UUID): Double? =
        predictions.averageConfidenceByTenant(tenantId)
}
