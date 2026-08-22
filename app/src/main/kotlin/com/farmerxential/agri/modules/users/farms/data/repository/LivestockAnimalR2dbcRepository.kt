package com.farmerxential.agri.modules.users.farms.data.repository

import com.farmerxential.agri.modules.users.farms.data.entity.LivestockAnimalEntity
import kotlinx.coroutines.flow.Flow
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface LivestockAnimalR2dbcRepository : CoroutineCrudRepository<LivestockAnimalEntity, UUID> {

    fun findAllByFarmId(farmId: UUID): Flow<LivestockAnimalEntity>

    suspend fun deleteAllByFarmId(farmId: UUID)
}
