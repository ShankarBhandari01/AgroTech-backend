package com.farmerxential.agri.modules.users.farmers.dto.response

import java.time.LocalDateTime
import java.util.UUID

/**
 * Raw R2DBC projection for the ranked-farmers query. It carries every farmer/user field plus a
 * `farms` column that is the json_agg of the farmer's plots as JSON *text* — R2DBC maps JSON onto a
 * String, never onto a typed List (see R2dbcCustomConversionsConfig). FarmerService parses that
 * text into List<FarmResponse> and assembles the outward [RankedFarmerResponse]. Keeping this
 * separate from the response DTO is what lets the query stay a single, N+1-free round trip while the
 * API still exposes a typed farms array.
 */
data class RankedFarmerRow(
    val id: UUID,
    val userId: UUID,
    val firstName: String?,
    val lastName: String?,
    val email: String?,
    val phone: String?,
    val address: String?,
    val profilePicture: String?,
    val nin: String?,
    val gender: String?,
    val dateOfBirth: LocalDateTime?,
    val householdSize: Int?,
    val dependents: Int?,
    val educationLevel: String?,
    val incomeBand: String?,
    val shocksExperienced: String?,
    val supportReceived: String?,
    val marketAccess: String?,
    val distanceToMarket: Double?,
    val vulnerabilityScore: Double?,
    val verificationStatus: String,
    val rejectionReason: String?,
    val createdBy: UUID?,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime,
    val status: String,
    val farms: String?
)
