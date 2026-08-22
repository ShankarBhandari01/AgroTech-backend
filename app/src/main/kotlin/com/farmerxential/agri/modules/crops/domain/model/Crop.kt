package com.farmerxential.agri.modules.crops.domain.model

import java.time.LocalDateTime
import java.util.UUID

/**
 * A crop the system knows about — global reference data, shared by every tenant.
 *
 * `farm_crops.crop_id` and `crop_health.crop_id` both point here, which is the whole reason it is a
 * table rather than a list of strings: it is what lets a farmer's crops be joined to the health data
 * for those crops.
 */
data class Crop(
    val id: UUID? = null,
    val name: String,
    val createdAt: LocalDateTime = LocalDateTime.now()
)
