package com.farmerxential.agri.modules.crops.domain.usecase

import com.farmerxential.agri.modules.crops.domain.model.Crop
import com.farmerxential.agri.modules.crops.domain.port.CropRepositoryPort
import kotlinx.coroutines.flow.Flow
import org.springframework.stereotype.Service

interface CropService {
    fun getAllCrops(): Flow<Crop>
}

/** Read-only, matching Nest's own AdminDashboardRepository (which never exposed crop mutation endpoints either). */
@Service
class CropServiceImpl(
    private val cropRepository: CropRepositoryPort
) : CropService {
    override fun getAllCrops(): Flow<Crop> = cropRepository.findAll()
}
