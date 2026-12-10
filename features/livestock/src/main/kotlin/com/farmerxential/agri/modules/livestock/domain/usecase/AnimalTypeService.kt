package com.farmerxential.agri.modules.livestock.domain.usecase

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.livestock.domain.model.AnimalType
import kotlinx.coroutines.flow.Flow
import java.math.BigDecimal
import java.util.UUID

interface AnimalTypeService {
    /** The whole catalogue, for turning a herd's stored type ids back into names. */
    fun getAll(): Flow<AnimalType>

    /** One page, for administration. */
    suspend fun page(search: String?, page: Int, limit: Int): PagedResponse<AnimalType>
    suspend fun create(name: String, tluFactor: BigDecimal): AnimalType
    suspend fun update(id: UUID, name: String?, tluFactor: BigDecimal?): AnimalType
    suspend fun delete(id: UUID)
}
