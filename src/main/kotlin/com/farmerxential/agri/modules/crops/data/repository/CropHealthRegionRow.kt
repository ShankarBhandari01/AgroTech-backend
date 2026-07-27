package com.farmerxential.agri.modules.crops.data.repository

import org.springframework.data.relational.core.mapping.Column
import java.util.UUID

/**
 * R2DBC DTO projection for the region-level crop-health read used by the admin dashboard. Unlike
 * [com.farmerxential.agri.modules.crops.data.entity.CropHealthEntity] (crop_health columns only),
 * this carries the joined region name and crop name so the dashboard can render/match rows by
 * region without a second round-trip.
 *
 * @Column is set explicitly on every field — this codebase's R2DBC mapping does not auto-convert
 * snake_case column names to camelCase properties (see CropHealthEntity, which annotates each
 * column the same way), so the query's snake_case aliases must be pinned here to bind correctly.
 */
data class CropHealthRegionRow(
    @Column("region_id") val regionId: UUID,
    @Column("region_name") val regionName: String,
    @Column("crop_name") val cropName: String,
    @Column("stage") val stage: String,
    @Column("ndvi_score") val ndviScore: Float,
    @Column("pest_pressure") val pestPressure: Float,
    @Column("disease_incidence") val diseaseIncidence: Float,
    @Column("yield_forecast_pct") val yieldForecastPct: Float
)
