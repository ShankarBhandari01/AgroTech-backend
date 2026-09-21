package com.farmerxential.agri.modules.interventions.domain.model

import java.time.LocalDate
import java.util.UUID

/**
 * What the caller is narrowing the list down to. Travels as one object so that adding a filter is
 * one field here rather than one more parameter on the port, the adapter, the service and the
 * controller — the signature churn that makes people stop adding filters.
 *
 * Every field null means "everything for this tenant", which is what the dashboard widget asks for.
 */
data class InterventionFilters(
    val status: InterventionStatus? = null,
    val type: String? = null,
    val workerId: UUID? = null,
    val regionId: UUID? = null,
    /** Inclusive lower bound on `scheduled_date`. Rows with no schedule are excluded once either bound is set. */
    val from: LocalDate? = null,
    /** Inclusive upper bound on `scheduled_date`. */
    val to: LocalDate? = null
)
