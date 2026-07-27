package com.farmerxential.agri.modules.farmers.domain.model

import com.farmerxential.agri.core.enums.FarmerVerificationStatus
import java.time.LocalDateTime
import java.util.UUID

/**
 * Plain business model for a farmer profile. [crops]/[shocksExperienced] are raw JSON text — the
 * R2DBC-specific [io.r2dbc.postgresql.codec.Json] wrapper stays in the data layer. Unlike
 * [com.farmerxential.agri.modules.farmers.data.entity.FarmerProfileEntity], this carries no
 * Persistable/isNewProfile insert-vs-update signal — that's a pure R2DBC concern, handled by
 * [com.farmerxential.agri.modules.farmers.domain.port.FarmerRepositoryPort] exposing separate
 * `create`/`update` operations instead of a single ambiguous `save`.
 */
data class Farmer(
    val userId: UUID,
    val tenantId: UUID,
    val farmSize: String? = null,
    val location: String? = null,
    val state: String? = null,
    val lga: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val profilePicture: String? = null,
    val regionId: UUID? = null,
    val nin: String? = null,
    val gender: String? = null,
    val dateOfBirth: LocalDateTime? = null,
    val householdSize: Int? = null,
    val dependents: Int? = null,
    val educationLevel: String? = null,
    val landTenure: String? = null,
    val farmPhoto: String? = null,
    val crops: String? = null,
    val incomeBand: String? = null,
    val shocksExperienced: String? = null,
    val supportReceived: String? = null,
    val marketAccess: String? = null,
    val distanceToMarket: Double? = null,
    val vulnerabilityScore: Double? = 0.0,
    val verificationStatus: String = FarmerVerificationStatus.PENDING.name,
    val rejectionReason: String? = null,
    val createdAt: LocalDateTime = LocalDateTime.now(),
    val updatedAt: LocalDateTime = LocalDateTime.now()
)
