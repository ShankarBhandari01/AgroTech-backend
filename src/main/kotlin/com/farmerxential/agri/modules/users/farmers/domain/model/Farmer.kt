package com.farmerxential.agri.modules.users.farmers.domain.model

import com.farmerxential.agri.core.enums.FarmerVerificationStatus
import com.farmerxential.agri.modules.users.farms.dto.response.FarmResponse
import java.time.LocalDateTime
import java.util.UUID

/**
 * Plain business model for a farmer profile — the *person* only. Farm-specific data (size,
 * coordinates, crops, location, tenure, ...) moved to the `farms` table (1:N) and is surfaced here
 * through [farms]; it is populated by the service on detail reads and defaults empty otherwise.
 * [shocksExperienced] is raw JSON text — the R2DBC-specific [io.r2dbc.postgresql.codec.Json] wrapper
 * stays in the data layer. Unlike
 * [com.farmerxential.agri.modules.users.farmers.data.entity.FarmerProfileEntity], this carries no
 * Persistable/isNewProfile insert-vs-update signal — that's a pure R2DBC concern, handled by
 * [com.farmerxential.agri.modules.users.farmers.domain.port.FarmerRepositoryPort] exposing separate
 * `create`/`update` operations instead of a single ambiguous `save`.
 */
data class Farmer(
    val userId: UUID,
    val tenantId: UUID,
    val profilePicture: String? = null,
    val nin: String? = null,
    val gender: String? = null,
    val dateOfBirth: LocalDateTime? = null,
    val householdSize: Int? = null,
    val dependents: Int? = null,
    val educationLevel: String? = null,
    val incomeBand: String? = null,
    val shocksExperienced: String? = null,
    val supportReceived: String? = null,
    val marketAccess: String? = null,
    val distanceToMarket: Double? = null,
    val vulnerabilityScore: Double? = 0.0,
    val verificationStatus: String = FarmerVerificationStatus.PENDING.name,
    val rejectionReason: String? = null,
    val createdAt: LocalDateTime = LocalDateTime.now(),
    val updatedAt: LocalDateTime = LocalDateTime.now(),
    val farms: List<FarmResponse> = emptyList()
)
