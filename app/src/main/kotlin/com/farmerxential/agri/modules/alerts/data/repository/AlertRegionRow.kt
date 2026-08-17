package com.farmerxential.agri.modules.alerts.data.repository

import org.springframework.data.relational.core.mapping.Column
import java.time.LocalDateTime
import java.util.UUID

/**
 * R2DBC projection for the dashboard alert read: alerts columns plus the joined region name.
 * @Column is pinned on every field because this codebase's R2DBC mapping does not auto-convert
 * snake_case columns to camelCase properties (see CropHealthRegionRow / AlertEntity).
 */
data class AlertRegionRow(
    @Column("id") val id: UUID,
    @Column("region_id") val regionId: UUID?,
    @Column("region_name") val regionName: String?,
    @Column("level") val level: String,
    @Column("type") val type: String,
    @Column("title") val title: String,
    @Column("description") val description: String?,
    @Column("affected_farmers") val affectedFarmers: Int,
    @Column("affected_hectares") val affectedHectares: Double,
    @Column("crop") val crop: String?,
    @Column("issued_at") val issuedAt: LocalDateTime,
    @Column("expires_at") val expiresAt: LocalDateTime?,
    @Column("status") val status: String,
    @Column("assigned_to") val assignedTo: UUID?,
    @Column("risk_score") val riskScore: Double
)
