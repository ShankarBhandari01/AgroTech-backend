package com.farmerxential.agri.modules.dashboard.dto.response

data class ExtensionWorkerReportItem(
    val id: String,
    val userId: String,
    val name: String,
    val email: String,
    val phone: String,
    val regionId: String,
    val regionName: String,
    /**
     * Farmers this worker registered — `count(*)` over users they created, not a stored column.
     *
     * Replaces `activeCases`, which read `extension_worker_profiles.active_cases`: an integer only
     * ever written by an admin typing into the worker edit form, or defaulted to 0 at registration.
     * Nothing incremented it when a farmer was registered, so every consumer of this report drew
     * zeros — the caseload stat card, the caseload chart, and the worker profile bar.
     */
    val farmersRegistered: Int,
    val specialties: List<String>
)
