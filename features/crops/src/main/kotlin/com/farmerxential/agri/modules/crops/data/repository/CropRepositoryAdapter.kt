package com.farmerxential.agri.modules.crops.data.repository

import com.farmerxential.agri.modules.crops.data.entity.CropEntity
import com.farmerxential.agri.modules.crops.domain.model.Crop
import com.farmerxential.agri.modules.crops.domain.port.CropRepositoryPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class CropRepositoryAdapter(
    private val repository: CropR2dbcRepository
) : CropRepositoryPort {

    override fun findAll(): Flow<Crop> = repository.findAll().map { it.toDomain() }

    override suspend fun findById(id: UUID): Crop? = repository.findById(id)?.toDomain()

    override suspend fun findByNameIgnoreCase(name: String): Crop? =
        repository.findByNameIgnoreCase(name)?.toDomain()

    // id is null on a new crop; the DB assigns it via gen_random_uuid(), so R2DBC treats this as an
    // insert. A non-null id is the rename path and updates in place.
    override suspend fun save(crop: Crop): Crop = repository.save(crop.toEntity()).toDomain()

    override suspend fun deleteById(id: UUID) = repository.deleteById(id)

    override suspend fun usageCount(id: UUID): Long = repository.usageCount(id)

    override suspend fun findPage(search: String?, limit: Int, offset: Int): List<Crop> =
        repository.findPage(search, limit, offset).map { it.toDomain() }.toList()

    override suspend fun countMatching(search: String?): Long = repository.countMatching(search)

    private fun CropEntity.toDomain() = Crop(id = id, name = name, createdAt = createdAt)

    private fun Crop.toEntity() = CropEntity(id = id, name = name, createdAt = createdAt)
}
