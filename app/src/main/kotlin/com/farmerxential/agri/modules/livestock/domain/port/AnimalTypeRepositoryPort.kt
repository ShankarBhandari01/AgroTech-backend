package com.farmerxential.agri.modules.livestock.domain.port

import com.farmerxential.agri.modules.livestock.domain.model.AnimalType
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface AnimalTypeRepositoryPort {
    fun findAll(): Flow<AnimalType>
    suspend fun findById(id: UUID): AnimalType?
    suspend fun findByNameIgnoreCase(name: String): AnimalType?
    suspend fun save(animalType: AnimalType): AnimalType
    suspend fun deleteById(id: UUID)
    suspend fun usageCount(id: UUID): Long

    suspend fun findPage(search: String?, limit: Int, offset: Int): List<AnimalType>
    suspend fun countMatching(search: String?): Long
}
