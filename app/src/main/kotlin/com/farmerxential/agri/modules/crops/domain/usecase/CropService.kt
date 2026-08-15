package com.farmerxential.agri.modules.crops.domain.usecase

import com.farmerxential.agri.modules.crops.domain.model.Crop
import kotlinx.coroutines.flow.Flow

interface CropService {
    fun getAllCrops(): Flow<Crop>
}
