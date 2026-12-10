package com.farmerxential.agri.modules.users.farmers.data.repository

import com.farmerxential.agri.contracts.farmer.FarmerRiskProfile
import com.farmerxential.agri.modules.users.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerRepositoryPort
import org.springframework.stereotype.Component
import java.time.LocalDateTime
import java.util.UUID

@Component
class FarmerRiskProfileAdapter(private val farmers: FarmerRepositoryPort) : FarmerRiskProfile {

    override suspend fun resolveFarmerUserId(farmerOrUserId: UUID): UUID? = resolve(farmerOrUserId)?.userId

    override suspend fun recordVulnerabilityScore(farmerOrUserId: UUID, score: Double): Boolean {
        val farmer = resolve(farmerOrUserId) ?: return false
        farmers.update(farmer.copy(vulnerabilityScore = score, updatedAt = LocalDateTime.now()))
        return true
    }

    private suspend fun resolve(id: UUID): Farmer? = farmers.findByUserId(id) ?: farmers.findById(id)
}
