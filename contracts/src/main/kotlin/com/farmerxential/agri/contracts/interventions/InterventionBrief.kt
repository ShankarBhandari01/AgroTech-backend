package com.farmerxential.agri.contracts.interventions

import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

/** An intervention as a reporting surface renders it. [status] is the wire spelling, e.g. `in_progress`. */
data class InterventionBrief(
    val id: UUID?,
    val title: String,
    val regionId: UUID?,
    val extensionWorkerId: UUID?,
    val type: String,
    val status: String,
    val scheduledDate: LocalDate?,
    val notes: String?,
    val outcome: String?,
    val createdAt: LocalDateTime,
)
