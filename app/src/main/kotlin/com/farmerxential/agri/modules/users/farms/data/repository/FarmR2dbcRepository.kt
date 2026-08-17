package com.farmerxential.agri.modules.users.farms.data.repository

import com.farmerxential.agri.modules.users.farms.data.entity.FarmEntity
import kotlinx.coroutines.flow.Flow
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface FarmR2dbcRepository : CoroutineCrudRepository<FarmEntity, UUID> {
    fun findByFarmerProfileId(farmerProfileId: UUID): Flow<FarmEntity>
    suspend fun deleteByFarmerProfileId(farmerProfileId: UUID)
}
