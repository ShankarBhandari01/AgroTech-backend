package com.farmerxential.agri.modules.users.farms.data.entity

import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

/**
 * A row of `fish_units` (V47). The PK is `farm_id`: a farm row IS one production unit, so this is
 * 1:1 and a surrogate id would be a second way to name the same thing.
 *
 * Every enum-valued column is a plain String here and a CHECK constraint in the database. The
 * conversion to the typed [com.farmerxential.agri.modules.users.farms.domain.model.FishUnit] happens
 * at the adapter boundary, the way the rest of this module handles it.
 */
@Table("fish_units")
data class FishUnitEntity(
    @Column("farm_id")
    val farmId: UUID,

    @Column("tenant_id")
    val tenantId: UUID,

    @Column("culture_system")
    val cultureSystem: String? = null,

    @Column("unit_count")
    val unitCount: Int? = null,

    @Column("unit_size")
    val unitSize: String? = null,

    @Column("stocking_quantity")
    val stockingQuantity: Int? = null,

    @Column("production_stage")
    val productionStage: String? = null,

    @Column("water_source")
    val waterSource: String? = null,

    @Column("feed_type")
    val feedType: String? = null,

    @Column("feed_affordability")
    val feedAffordability: String,

    @Column("species_other")
    val speciesOther: String? = null,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now(),

    @Column("updated_at")
    val updatedAt: LocalDateTime = LocalDateTime.now()
)
