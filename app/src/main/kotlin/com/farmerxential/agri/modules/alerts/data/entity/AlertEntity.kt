package com.farmerxential.agri.modules.alerts.data.entity

import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

@Table("alerts")
data class AlertEntity(
    @Id
    val id: UUID? = null,

    @Column("tenant_id")
    val tenantId: UUID? = null,

    @Column("region_id")
    val regionId: UUID? = null,

    @Column("level")
    val level: String = "medium",

    @Column("type")
    val type: String,

    @Column("title")
    val title: String,

    @Column("description")
    val description: String? = null,

    @Column("affected_farmers")
    val affectedFarmers: Int = 0,

    @Column("affected_hectares")
    val affectedHectares: Double = 0.0,

    @Column("crop")
    val crop: String? = null,

    @Column("issued_at")
    val issuedAt: LocalDateTime = LocalDateTime.now(),

    @Column("expires_at")
    val expiresAt: LocalDateTime? = null,

    @Column("status")
    val status: String = "active",

    @Column("assigned_to")
    val assignedTo: UUID? = null,

    @Column("risk_score")
    val riskScore: Double = 0.0,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now(),

    @Column("updated_at")
    val updatedAt: LocalDateTime = LocalDateTime.now()
)
