package com.farmerxential.agri.modules.regions.domain.model

import java.math.BigDecimal
import java.util.UUID

/**
 * Plain business model for a region — carries no persistence annotations (@Table/@Column/@Id).
 * The data layer's [com.farmerxential.agri.modules.regions.data.entity.RegionEntity] is the only
 * thing that knows how a region is stored; domain/presentation code depends on this instead.
 */
data class Region(
    val id: UUID?,
    val name: String,
    val district: String,
    val latitude: BigDecimal,
    val longitude: BigDecimal,
    val areaHectares: Int,
    val farmersCount: Int
)
