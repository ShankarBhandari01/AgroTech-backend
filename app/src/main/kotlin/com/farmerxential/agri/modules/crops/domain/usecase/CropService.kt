package com.farmerxential.agri.modules.crops.domain.usecase

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.crops.domain.model.Crop
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface CropService {
    /** The whole catalogue. Used to turn a farm's stored crop ids back into names. */
    fun getAllCrops(): Flow<Crop>

    /** One page of it, for administration — the read that grows as the catalogue does. */
    suspend fun page(search: String?, page: Int, limit: Int): PagedResponse<Crop>
    suspend fun create(name: String): Crop
    suspend fun rename(id: UUID, name: String): Crop
    suspend fun delete(id: UUID)
}
