package com.farmerxential.agri.modules.users.farmers.dto.request

import com.farmerxential.agri.modules.users.farms.dto.request.FarmRequest
import jakarta.validation.constraints.PositiveOrZero

/**
 * Create/update payload for a farmer. Person-level fields stay here; all land-plot fields moved into
 * the nested [farms] array (1:N) — each element is one plot, with optional id for edits. A create
 * with two entries in [farms] registers two plots at once ("Add Another Farm" in the UI).
 */
data class UpdateFarmerProfileRequest(
    val nin: String? = null,
    val gender: String? = null,
    @field:PositiveOrZero(message = "Household size must be zero or positive")
    val householdSize: Int? = null,
    @field:PositiveOrZero(message = "Dependents must be zero or positive")
    val dependents: Int? = null,
    val educationLevel: String? = null,
    val incomeBand: String? = null,
    val supportReceived: String? = null,
    val marketAccess: String? = null,
    val distanceToMarket: Double? = null,
    val verificationStatus: String? = null,
    val dateOfBirth: String? = null,
    val farms: List<FarmRequest>? = null,
    /**
     * Storage keys of verification documents uploaded for this farmer (V54).
     *
     * Keys only. The document TYPE was recorded on the media row at upload, where the file and the
     * answer were both in hand — asking the client to restate it here would let the two disagree,
     * and the row is the one a reviewer reads.
     *
     * Naming them is what adopts them: an uploaded document nobody claims is swept as an abandoned
     * staging file 24 hours later, exactly like an unclaimed photo.
     */
    val verificationDocuments: List<String>? = null
)
