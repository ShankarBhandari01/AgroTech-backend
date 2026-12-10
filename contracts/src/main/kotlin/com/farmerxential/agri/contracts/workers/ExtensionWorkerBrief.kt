package com.farmerxential.agri.contracts.workers

import java.util.UUID

/** An extension worker's assignment, for reporting surfaces. */
data class ExtensionWorkerBrief(
    val id: UUID,
    val userId: UUID,
    val regionId: UUID,
    val activeCases: Int,
)
