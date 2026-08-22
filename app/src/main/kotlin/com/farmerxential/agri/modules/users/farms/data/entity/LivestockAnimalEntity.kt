package com.farmerxential.agri.modules.users.farms.data.entity

import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

/**
 * A row of `livestock_animals` (V47, retyped by V49) — one per animal type kept, per §4.3.
 *
 * `count` is `animal_count` in the database: naming a column after an aggregate function is a trap
 * not worth setting.
 */
@Table("livestock_animals")
data class LivestockAnimalEntity(
    @Id
    val id: UUID? = null,

    @Column("farm_id")
    val farmId: UUID,

    @Column("tenant_id")
    val tenantId: UUID,

    /** References `animal_types`, which carries the TLU factor the score weighs the herd with. */
    @Column("animal_type_id")
    val animalTypeId: UUID,

    @Column("animal_count")
    val animalCount: Int = 0,

    @Column("purpose")
    val purpose: String? = null,

    @Column("feed_type")
    val feedType: String? = null,

    @Column("feed_affordability")
    val feedAffordability: String,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now()
)
