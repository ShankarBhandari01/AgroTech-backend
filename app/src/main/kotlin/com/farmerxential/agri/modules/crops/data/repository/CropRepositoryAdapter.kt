package com.farmerxential.agri.modules.crops.data.repository

import com.farmerxential.agri.modules.crops.data.entity.CropEntity
import com.farmerxential.agri.modules.crops.domain.model.Crop
import com.farmerxential.agri.modules.crops.domain.port.CropRepositoryPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.springframework.stereotype.Component

@Component
class CropRepositoryAdapter(
    private val repository: CropR2dbcRepository
) : CropRepositoryPort {
    override fun findAll(): Flow<Crop> = repository.findAll().map { it.toDomain() }

    private fun CropEntity.toDomain() = Crop(id = id, name = name, createdAt = createdAt)
}
