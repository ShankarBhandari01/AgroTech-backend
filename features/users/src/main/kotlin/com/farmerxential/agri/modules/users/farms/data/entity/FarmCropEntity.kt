package com.farmerxential.agri.modules.users.farms.data.entity

import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

/**
 * Composite PK (farm_id, crop_id) — no separate id column, the same pattern
 * ExtensionWorkerSpecialtyEntity uses for its join table.
 *
 * This is what replaced the free-text `farms.crops` array, and the point of it is [cropId]: a real
 * foreign key into the same `crops` rows that `crop_health.crop_id` references, so a farmer's crops
 * can finally be joined to the health data for those crops.
 */
@Table("farm_crops")
data class FarmCropEntity(
    @Column("farm_id")
    val farmId: UUID,

    @Column("crop_id")
    val cropId: UUID,

    @Column("tenant_id")
    val tenantId: UUID,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now()
)
