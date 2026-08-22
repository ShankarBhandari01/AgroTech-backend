package com.farmerxential.agri.modules.users.farms.dto.response

import org.springframework.data.relational.core.mapping.Column
import java.util.UUID

/**
 * One row of the admin production-unit list — both the R2DBC projection and the wire shape, the way
 * RankedFarmerRow already is for the ranked-farmer query.
 *
 * [summary] is built in SQL rather than assembled per row in Kotlin: "12 goats, 40 poultry" needs the
 * animals table, and doing that per row would be an N+1 over a list an admin pages through.
 */
data class ProductionUnitRow(
    val id: UUID,

    @Column("production_type")
    val productionType: String,

    @Column("farmer_profile_id")
    val farmerProfileId: UUID,

    @Column("farmer_name")
    val farmerName: String?,

    val state: String?,
    val lga: String?,
    val location: String?,

    @Column("farm_size")
    val farmSize: String?,

    @Column("photo_verified")
    val photoVerified: Boolean?,

    /** What this unit holds, in one line: crop names, "2 unit(s) · CATFISH", "12 goats". */
    val summary: String?
)
