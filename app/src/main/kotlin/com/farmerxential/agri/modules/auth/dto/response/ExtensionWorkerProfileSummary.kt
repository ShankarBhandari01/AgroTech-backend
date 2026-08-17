package com.farmerxential.agri.modules.auth.dto.response

import java.util.UUID

data class ExtensionWorkerProfileSummary(
    val regionId: UUID?,
    val activeCases: Int,
    val region: RegionSummary?,
    val specialties: List<SpecialtySummary>
)
