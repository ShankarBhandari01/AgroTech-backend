package com.farmerxential.agri.modules.users.dto.response

/** Extension-worker directory summary — present only on rows that have the EXTENSION_WORKER role. */
data class WorkerSummary(
    val regionName: String?,
    val activeCases: Int,
    val specialties: List<String>
)
