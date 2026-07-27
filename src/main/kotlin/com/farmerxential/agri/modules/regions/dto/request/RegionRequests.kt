package com.farmerxential.agri.modules.regions.dto.request

import jakarta.validation.constraints.DecimalMax
import jakarta.validation.constraints.DecimalMin
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.PositiveOrZero
import java.math.BigDecimal

data class CreateRegionRequest(
    @field:NotBlank(message = "Name is required")
    val name: String,

    val district: String? = null,

    @field:DecimalMin(value = "-90.0", message = "Latitude must be between -90 and 90")
    @field:DecimalMax(value = "90.0", message = "Latitude must be between -90 and 90")
    val latitude: BigDecimal? = null,

    @field:DecimalMin(value = "-180.0", message = "Longitude must be between -180 and 180")
    @field:DecimalMax(value = "180.0", message = "Longitude must be between -180 and 180")
    val longitude: BigDecimal? = null,

    @field:PositiveOrZero(message = "Area hectares must be zero or positive")
    val areaHectares: Int? = null,

    @field:PositiveOrZero(message = "Farmers count must be zero or positive")
    val farmersCount: Int? = null
)

data class UpdateRegionRequest(
    val name: String? = null,
    val district: String? = null,

    @field:DecimalMin(value = "-90.0", message = "Latitude must be between -90 and 90")
    @field:DecimalMax(value = "90.0", message = "Latitude must be between -90 and 90")
    val latitude: BigDecimal? = null,

    @field:DecimalMin(value = "-180.0", message = "Longitude must be between -180 and 180")
    @field:DecimalMax(value = "180.0", message = "Longitude must be between -180 and 180")
    val longitude: BigDecimal? = null,

    @field:PositiveOrZero(message = "Area hectares must be zero or positive")
    val areaHectares: Int? = null,

    @field:PositiveOrZero(message = "Farmers count must be zero or positive")
    val farmersCount: Int? = null
)
