package com.farmerxential.agri.modules.auth.dto.response

import java.util.UUID

data class FarmerProfileSummary(
    val verificationStatus: String,
    val vulnerabilityScore: Double?,
    val regionId: UUID?,
    val region: RegionSummary?
)
