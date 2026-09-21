package com.farmerxential.agri.modules.livestock.data.repository

import com.farmerxential.agri.modules.livestock.data.entity.AnimalTypeEntity
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface AnimalTypeR2dbcRepository : CoroutineCrudRepository<AnimalTypeEntity, UUID> {

    @Query("SELECT * FROM animal_types WHERE lower(btrim(name)) = lower(btrim(:name)) LIMIT 1")
    suspend fun findByNameIgnoreCase(name: String): AnimalTypeEntity?

    /** How many herds are recorded against this type — the count a refusal to delete reports. */
    @Query("SELECT count(*) FROM livestock_animals WHERE animal_type_id = :id")
    suspend fun usageCount(id: UUID): Long

    /** One page for the admin screen; `findAll` stays for the registration picker. */
    @Query("""
        SELECT * FROM animal_types
         WHERE (:search IS NULL OR name ILIKE '%' || :search || '%')
         ORDER BY lower(btrim(name))
         LIMIT :limit OFFSET :offset
    """)
    fun findPage(search: String?, limit: Int, offset: Int): Flow<AnimalTypeEntity>

    @Query("SELECT count(*) FROM animal_types WHERE (:search IS NULL OR name ILIKE '%' || :search || '%')")
    suspend fun countMatching(search: String?): Long
}
