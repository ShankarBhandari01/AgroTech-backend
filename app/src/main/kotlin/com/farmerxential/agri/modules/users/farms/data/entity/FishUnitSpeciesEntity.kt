package com.farmerxential.agri.modules.users.farms.data.entity

import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.util.UUID

/** Composite PK (farm_id, species) — the multi-select of §3.2, one row per species farmed. */
@Table("fish_unit_species")
data class FishUnitSpeciesEntity(
    @Column("farm_id")
    val farmId: UUID,

    @Column("species")
    val species: String,

    @Column("tenant_id")
    val tenantId: UUID
)
