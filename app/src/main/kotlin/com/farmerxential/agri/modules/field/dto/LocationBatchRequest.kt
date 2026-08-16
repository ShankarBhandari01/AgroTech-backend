package com.farmerxential.agri.modules.field.dto

import jakarta.validation.Valid
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Size

/**
 * Batch upload. Capped because a device returning from a long offline stretch would otherwise
 * post its entire queue in one request — the cap makes it paginate instead of timing out, and
 * bounds the multi-row INSERT.
 */
data class LocationBatchRequest(
    @field:NotEmpty(message = "At least one fix is required")
    @field:Size(max = 500, message = "At most 500 fixes per batch")
    @field:Valid
    val batch: List<LocationFix>
)
