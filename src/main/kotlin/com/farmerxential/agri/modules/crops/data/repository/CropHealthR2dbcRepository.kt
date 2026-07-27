package com.farmerxential.agri.modules.crops.data.repository

import com.farmerxential.agri.modules.crops.data.entity.CropHealthEntity
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface CropHealthR2dbcRepository : CoroutineCrudRepository<CropHealthEntity, UUID> {

    fun findAllByRegionId(regionId: UUID): Flow<CropHealthEntity>

    // Crop health has no tenant/farmer linkage of its own — it's scoped by region+crop. This
    // aggregates across the regions where the given tenant's farmers actually are, which is the
    // closest real proxy for "this tenant's crop health" available in the schema. Filters on
    // farmer_profiles.tenant_id directly (added this session's tenant-scoping migration) rather
    // than joining through users — the same fix already applied to FarmerR2dbcRepository.
    @Query(
        """
        SELECT ch.* FROM crop_health ch
        WHERE ch.region_id IN (
            SELECT DISTINCT fp.region_id FROM farmer_profiles fp
            WHERE fp.tenant_id = :tenantId AND fp.region_id IS NOT NULL
        )
        ORDER BY ch.updated_at DESC
        """
    )
    fun findAllForTenantRegions(tenantId: UUID): Flow<CropHealthEntity>

    // Same tenant scoping as findAllForTenantRegions, but joined to regions/crops so each row
    // carries its region name and crop name — what the dashboard's per-region crop-health list
    // renders and matches on. LEFT JOIN on crops so a health row with a null/unknown crop still
    // appears (COALESCE gives it a placeholder label rather than dropping the row).
    @Query(
        """
        SELECT ch.region_id            AS region_id,
               r.name                  AS region_name,
               COALESCE(c.name, 'Mixed') AS crop_name,
               ch.stage                AS stage,
               ch.ndvi_score           AS ndvi_score,
               ch.pest_pressure        AS pest_pressure,
               ch.disease_incidence    AS disease_incidence,
               ch.yield_forecast_pct   AS yield_forecast_pct
        FROM crop_health ch
        JOIN regions r ON r.id = ch.region_id
        LEFT JOIN crops c ON c.id = ch.crop_id
        WHERE ch.region_id IN (
            SELECT DISTINCT fp.region_id FROM farmer_profiles fp
            WHERE fp.tenant_id = :tenantId AND fp.region_id IS NOT NULL
        )
        ORDER BY ch.updated_at DESC
        """
    )
    fun findRegionCropHealthForTenant(tenantId: UUID): Flow<CropHealthRegionRow>
}
