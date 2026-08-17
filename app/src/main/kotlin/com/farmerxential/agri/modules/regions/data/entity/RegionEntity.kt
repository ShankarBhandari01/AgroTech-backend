package com.farmerxential.agri.modules.regions.data.entity

import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.math.BigDecimal
import java.util.UUID

@Table("regions")
data class RegionEntity(
    @Id
    val id: UUID? = null,

    @Column("name")
    val name: String,

    @Column("district")
    val district: String,

    @Column("latitude")
    val latitude: BigDecimal,

    @Column("longitude")
    val longitude: BigDecimal,

    @Column("area_hectares")
    val areaHectares: Int,

    @Column("farmers_count")
    val farmersCount: Int
)
