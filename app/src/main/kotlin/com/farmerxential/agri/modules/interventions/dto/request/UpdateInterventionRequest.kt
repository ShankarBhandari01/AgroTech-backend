package com.farmerxential.agri.modules.interventions.dto.request

import java.time.LocalDate
import java.util.UUID

/**
 * A partial edit: every field is optional and null means "leave this alone".
 *
 * That does mean null cannot also mean "clear it". For text, send an empty string. For the worker,
 * use the assign endpoint, which is where clearing an assignment belongs anyway. The alternative —
 * a wrapper type per field to tell absent from null — is a lot of machinery to let one screen
 * blank out a region.
 *
 * Status is NOT here on purpose. It has its own endpoint because it has rules; hiding a transition
 * inside a general edit is how a row ends up completed by a typo.
 */
data class UpdateInterventionRequest(
    val title: String? = null,
    val type: String? = null,
    val regionId: UUID? = null,
    val scheduledDate: LocalDate? = null,
    val notes: String? = null,
    val outcome: String? = null
)
