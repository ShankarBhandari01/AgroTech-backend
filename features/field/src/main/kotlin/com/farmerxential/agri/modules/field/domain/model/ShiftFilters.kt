package com.farmerxential.agri.modules.field.domain.model

import java.time.OffsetDateTime

data class ShiftFilters(
    val since: OffsetDateTime,
    val until: OffsetDateTime,
    val openOnly: Boolean,
    /** Minimum shift duration in minutes — the "time spent" filter. */
    val minMinutes: Long?,
    /** Case-insensitive match on the worker's name or email. */
    val search: String?
)
