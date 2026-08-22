package com.farmerxential.agri.modules.users.farms.data.entity

import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

/** A row of `livestock_holdings` (V47). PK is `farm_id`, for the same reason FishUnitEntity's is. */
@Table("livestock_holdings")
data class LivestockHoldingEntity(
    @Column("farm_id")
    val farmId: UUID,

    @Column("tenant_id")
    val tenantId: UUID,

    @Column("housing_system")
    val housingSystem: String? = null,

    @Column("water_access")
    val waterAccess: String? = null,

    @Column("veterinary_access")
    val veterinaryAccess: String? = null,

    @Column("recent_loss_count")
    val recentLossCount: Int? = null,

    @Column("recent_loss_cause")
    val recentLossCause: String? = null,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now(),

    @Column("updated_at")
    val updatedAt: LocalDateTime = LocalDateTime.now()
)
