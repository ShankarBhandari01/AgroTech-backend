package com.farmerxential.agri.contracts.regions

import java.math.BigDecimal
import java.util.UUID

/**
 * A region as other features need it: a name to label rows with, and a position to ask the weather
 * service about. [id] is nullable because the region model's is — a row read from the database
 * always has one.
 */
data class RegionBrief(
    val id: UUID?,
    val name: String,
    val latitude: BigDecimal,
    val longitude: BigDecimal,
)
