package com.farmerxential.agri.modules.users.farmers.data.repository

import com.farmerxential.agri.modules.users.farmers.data.entity.FarmersMlProfileEntity
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface FarmersMlProfileR2dbcRepository : CoroutineCrudRepository<FarmersMlProfileEntity, UUID> {
    suspend fun findByFarmerId(farmerId: UUID): FarmersMlProfileEntity?
}
