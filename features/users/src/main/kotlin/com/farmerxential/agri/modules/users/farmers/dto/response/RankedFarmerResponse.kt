package com.farmerxential.agri.modules.users.farmers.dto.response

import com.farmerxential.agri.modules.users.farms.dto.response.FarmResponse
import java.time.LocalDateTime
import java.util.UUID

/**
 * The admin ranked-farmers row. A farmer's identity (name/email/phone/address) lives on the `users`
 * row, the person-level agronomic/vulnerability data on `farmer_profiles`, and each land plot in
 * the `farms` table (1:N). This flattens identity + profile into one shape and nests the plots under
 * [farms]. `id` is the userId (the frontend keys rows and profile lookups on `.id`).
 *
 * Farm-specific attributes (size, coordinates, crops, location, tenure, ...) moved off this DTO and
 * onto [FarmResponse] as part of the Farm/Farmer normalization — they belong to the land, not the
 * person. The service builds this from a [RankedFarmerRow] by parsing that row's json_agg farms text.
 */
data class RankedFarmerResponse(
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
    /**
     * [createdBy], resolved to a name for display. Null when nobody registered them (a
     * self-registration) or when that account has since been deleted — a reader cannot act on the
     * difference, so both render the same.
     *
     * Resolved in one batched lookup per page, never per row: see UserRepositoryPort.displayNamesByIds.
     */
    val createdByName: String? = null,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime,
    val status: String,
    val farms: List<FarmResponse> = emptyList()
)
