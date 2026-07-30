package com.farmerxential.agri.modules.alerts.domain.model

import java.time.LocalDateTime
import java.util.UUID

/**
 * A tenant-scoped agronomic risk/warning alert shown on the dashboard. Carries the joined
 * region name (a read-time denormalisation, like RegionCropHealth) so the dashboard can render
 * "Fall Armyworm in Adamawa" without a second lookup.
 */
data class Alert(
    val id: UUID,
    val regionId: UUID?,
    val regionName: String?,
    val level: String,        // critical | high | medium | low
    val type: String,
    val title: String,
    val description: String?,
    val affectedFarmers: Int,
    val affectedHectares: Double,
    val crop: String?,
    val issuedAt: LocalDateTime,
    val expiresAt: LocalDateTime?,
    val status: String,       // active | acknowledged | resolved
    val assignedTo: UUID?,
    val riskScore: Double
)
