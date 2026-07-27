package com.farmerxential.agri.modules.crops.data.entity

import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

@Table("crop_health")
data class CropHealthEntity(
    @Id
    val id: UUID? = null,

    @Column("region_id")
    val regionId: UUID,

    @Column("crop_id")
    val cropId: UUID,

    @Column("ndvi_score")
    val ndviScore: Float,

    @Column("pest_pressure")
    val pestPressure: Float,

    @Column("disease_incidence")
    val diseaseIncidence: Float,

    @Column("yield_forecast_pct")
    val yieldForecastPct: Float,

    @Column("stage")
    val stage: String,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now(),

    @Column("updated_at")
    val updatedAt: LocalDateTime = LocalDateTime.now()
)
