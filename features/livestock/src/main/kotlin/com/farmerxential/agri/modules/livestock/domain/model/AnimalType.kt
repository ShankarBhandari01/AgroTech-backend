package com.farmerxential.agri.modules.livestock.domain.model

import java.math.BigDecimal
import java.util.UUID

/**
 * An animal a farmer can be recorded as keeping — global reference data, shared by every tenant, the
 * same as crops and specialties.
 *
 * [tluFactor] is what makes this more than a label. A vulnerability score cannot add 40 chickens to
 * 3 cattle, so a mixed herd is converted to Tropical Livestock Units — one TLU being a 250 kg
 * animal, hence cattle 0.7 and poultry 0.01. Carrying the factor on the row means adding an animal
 * type forces stating its weight; without that, a new type would silently contribute nothing to the
 * farmer's livestock units and under-score exactly the people this system exists to find.
 *
 * The seeded five are FAO/ILRI figures (rabbits interpolated), and they are a starting point for the
 * Niger Delta rather than settled truth — a scavenging local bird is smaller than the reference
 * animal 0.01 came from. Being a column rather than a constant is what makes tuning them not a
 * release.
 */
data class AnimalType(
    val id: UUID? = null,
    val name: String,
    val tluFactor: BigDecimal
)
