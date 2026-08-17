package com.farmerxential.agri.modules.crops.domain.port

import com.farmerxential.agri.modules.crops.domain.model.Crop
import kotlinx.coroutines.flow.Flow

interface CropRepositoryPort {
    fun findAll(): Flow<Crop>
}
