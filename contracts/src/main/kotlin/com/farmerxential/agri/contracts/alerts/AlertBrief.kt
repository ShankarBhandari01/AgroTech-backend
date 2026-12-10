package com.farmerxential.agri.contracts.alerts

import java.time.LocalDateTime
import java.util.UUID

/** An alert as a reporting surface renders it. */
data class AlertBrief(
    val id: UUID,
    val regionId: UUID?,
    val regionName: String?,
    /** critical | high | medium | low */
    val level: String,
    val type: String,
    val title: String,
    val description: String?,
    val affectedFarmers: Int,
    val affectedHectares: Double,
    val crop: String?,
    val issuedAt: LocalDateTime,
    val expiresAt: LocalDateTime?,
    /** active | acknowledged | resolved */
    val status: String,
    val assignedTo: UUID?,
    val riskScore: Double,
)
