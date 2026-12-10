package com.farmerxential.agri.modules.crops.domain.port

import com.farmerxential.agri.modules.crops.domain.model.Crop
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface CropRepositoryPort {
    fun findAll(): Flow<Crop>
    suspend fun findById(id: UUID): Crop?

    /** Matched trimmed and case-insensitively, the same rule V47's backfill and V48's seed use. */
    suspend fun findByNameIgnoreCase(name: String): Crop?

    suspend fun save(crop: Crop): Crop
    suspend fun deleteById(id: UUID)

    /**
     * How many rows point at this crop, across `farm_crops` and `crop_health` together.
     *
     * Both are real foreign keys with no `ON DELETE`, so a delete would fail anyway — but as a
     * constraint violation naming a constraint. This is what lets the refusal name the count instead.
     */
    suspend fun usageCount(id: UUID): Long

    /** One page of the catalogue for the admin screen. [findAll] stays for id→name resolution. */
    suspend fun findPage(search: String?, limit: Int, offset: Int): List<Crop>
    suspend fun countMatching(search: String?): Long
}
