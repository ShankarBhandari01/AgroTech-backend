package com.farmerxential.agri.modules.crops.data.repository

import com.farmerxential.agri.modules.crops.data.entity.CropEntity
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface CropR2dbcRepository : CoroutineCrudRepository<CropEntity, UUID> {

    @Query("SELECT * FROM crops WHERE lower(btrim(name)) = lower(btrim(:name)) ORDER BY created_at LIMIT 1")
    suspend fun findByNameIgnoreCase(name: String): CropEntity?

    /**
     * Both referencing tables in one round trip. A crop is deletable only if neither points at it,
     * and the caller needs the number, not just the fact.
     */
    @Query("""
        SELECT (SELECT count(*) FROM farm_crops  WHERE crop_id = :id)
             + (SELECT count(*) FROM crop_health WHERE crop_id = :id)
    """)
    suspend fun usageCount(id: UUID): Long

    /**
     * One page of the catalogue, for the admin screen.
     *
     * The unpaged `findAll` stays for the registration picker, which needs every crop to turn a
     * farm's stored ids back into names. Administration is the read that grows without bound as the
     * catalogue does, so it is the one that pages.
     */
    @Query("""
        SELECT * FROM crops
         WHERE (:search IS NULL OR name ILIKE '%' || :search || '%')
         ORDER BY lower(btrim(name))
         LIMIT :limit OFFSET :offset
    """)
    fun findPage(search: String?, limit: Int, offset: Int): Flow<CropEntity>

    @Query("SELECT count(*) FROM crops WHERE (:search IS NULL OR name ILIKE '%' || :search || '%')")
    suspend fun countMatching(search: String?): Long
}
