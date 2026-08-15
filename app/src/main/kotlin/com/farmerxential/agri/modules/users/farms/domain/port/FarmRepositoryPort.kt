package com.farmerxential.agri.modules.users.farms.domain.port

import com.farmerxential.agri.modules.users.farms.domain.model.Farm
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface FarmRepositoryPort {
    fun findByFarmerProfileId(farmerProfileId: UUID): Flow<Farm>
    suspend fun findById(id: UUID): Farm?
    suspend fun create(farm: Farm): Farm
    suspend fun update(farm: Farm): Farm
    suspend fun deleteByFarmerProfileId(farmerProfileId: UUID)
}
