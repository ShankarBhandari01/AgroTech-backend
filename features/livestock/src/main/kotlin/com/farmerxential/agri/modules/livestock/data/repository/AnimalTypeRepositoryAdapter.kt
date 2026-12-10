package com.farmerxential.agri.modules.livestock.data.repository

import com.farmerxential.agri.modules.livestock.data.entity.AnimalTypeEntity
import com.farmerxential.agri.modules.livestock.domain.model.AnimalType
import com.farmerxential.agri.modules.livestock.domain.port.AnimalTypeRepositoryPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class AnimalTypeRepositoryAdapter(
    private val repository: AnimalTypeR2dbcRepository
) : AnimalTypeRepositoryPort {

    override fun findAll(): Flow<AnimalType> = repository.findAll().map { it.toDomain() }

    override suspend fun findById(id: UUID): AnimalType? = repository.findById(id)?.toDomain()

    override suspend fun findByNameIgnoreCase(name: String): AnimalType? =
        repository.findByNameIgnoreCase(name)?.toDomain()

    override suspend fun save(animalType: AnimalType): AnimalType =
        repository.save(animalType.toEntity()).toDomain()

    override suspend fun deleteById(id: UUID) = repository.deleteById(id)

    override suspend fun usageCount(id: UUID): Long = repository.usageCount(id)

    override suspend fun findPage(search: String?, limit: Int, offset: Int): List<AnimalType> =
        repository.findPage(search, limit, offset).map { it.toDomain() }.toList()

    override suspend fun countMatching(search: String?): Long = repository.countMatching(search)

    private fun AnimalTypeEntity.toDomain() = AnimalType(id = id, name = name, tluFactor = tluFactor)

    private fun AnimalType.toEntity() = AnimalTypeEntity(id = id, name = name, tluFactor = tluFactor)
}
