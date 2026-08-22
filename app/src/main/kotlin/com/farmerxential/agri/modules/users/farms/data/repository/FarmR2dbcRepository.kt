package com.farmerxential.agri.modules.users.farms.data.repository

import com.farmerxential.agri.modules.users.farms.data.entity.FarmEntity
import com.farmerxential.agri.modules.users.farms.dto.response.ProductionUnitRow
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface FarmR2dbcRepository : CoroutineCrudRepository<FarmEntity, UUID> {
    fun findByFarmerProfileId(farmerProfileId: UUID): Flow<FarmEntity>
    suspend fun deleteByFarmerProfileId(farmerProfileId: UUID)

    /**
     * Every production unit in a tenant, with the farmer who owns it and a one-line summary of what
     * it holds.
     *
     * The tenant predicate is here as well as in RLS. Belt and braces is the house pattern —
     * FarmerR2dbcRepository does the same — and it is what makes the isolation assertable from a test
     * connecting as the migration superuser, which bypasses policies entirely.
     *
     * Each summary is a correlated subquery rather than a join: a join to livestock_animals would
     * multiply the farm row per animal type and need a GROUP BY over every selected column.
     */
    @Query("""
        SELECT
            f.id,
            f.production_type,
            f.farmer_profile_id,
            btrim(concat(u.first_name, ' ', u.last_name)) AS farmer_name,
            f.state, f.lga, f.location, f.farm_size, f.photo_verified,
            CASE f.production_type
                WHEN 'CROP' THEN (
                    SELECT string_agg(c.name, ', ' ORDER BY c.name)
                      FROM farm_crops fc JOIN crops c ON c.id = fc.crop_id
                     WHERE fc.farm_id = f.id)
                WHEN 'FISH' THEN (
                    SELECT concat_ws(' · ',
                               nullif(concat(fu.unit_count, ' unit(s)'), ' unit(s)'),
                               (SELECT string_agg(s.species, ', ' ORDER BY s.species)
                                  FROM fish_unit_species s WHERE s.farm_id = fu.farm_id))
                      FROM fish_units fu WHERE fu.farm_id = f.id)
                WHEN 'LIVESTOCK' THEN (
                    SELECT string_agg(la.animal_count || ' ' || lower(at.name), ', ' ORDER BY at.name)
                      FROM livestock_animals la
                      JOIN animal_types at ON at.id = la.animal_type_id
                     WHERE la.farm_id = f.id)
            END AS summary
        FROM farms f
        INNER JOIN users u ON u.id = f.farmer_profile_id
        WHERE f.tenant_id = :tenantId
          AND (:type IS NULL OR f.production_type = :type)
          AND (:state IS NULL OR f.state = :state)
          AND (:lga IS NULL OR f.lga = :lga)
          AND (:search IS NULL OR
               concat(u.first_name, ' ', u.last_name) ILIKE '%' || :search || '%' OR
               f.location ILIKE '%' || :search || '%' OR
               f.lga ILIKE '%' || :search || '%')
        ORDER BY f.created_at DESC
        LIMIT :limit OFFSET :offset
    """)
    fun listProductionUnits(
        tenantId: UUID,
        type: String?,
        state: String?,
        lga: String?,
        search: String?,
        limit: Int,
        offset: Int
    ): Flow<ProductionUnitRow>

    /** The same predicate as the page above; the two must stay in step or the pager lies. */
    @Query("""
        SELECT count(*)
        FROM farms f
        INNER JOIN users u ON u.id = f.farmer_profile_id
        WHERE f.tenant_id = :tenantId
          AND (:type IS NULL OR f.production_type = :type)
          AND (:state IS NULL OR f.state = :state)
          AND (:lga IS NULL OR f.lga = :lga)
          AND (:search IS NULL OR
               concat(u.first_name, ' ', u.last_name) ILIKE '%' || :search || '%' OR
               f.location ILIKE '%' || :search || '%' OR
               f.lga ILIKE '%' || :search || '%')
    """)
    suspend fun countProductionUnits(
        tenantId: UUID,
        type: String?,
        state: String?,
        lga: String?,
        search: String?
    ): Long
}
