package com.farmerxential.agri.modules.interventions.data.entity

import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

@Table("interventions")
data class InterventionEntity(
    @Id
    val id: UUID? = null,

    @Column("tenant_id")
    val tenantId: UUID? = null,

    @Column("title")
    val title: String,

    @Column("region_id")
    val regionId: UUID? = null,

    @Column("extension_worker_id")
    val extensionWorkerId: UUID? = null,

    @Column("type")
    val type: String,

    @Column("status")
    val status: String = "pending",

    @Column("scheduled_date")
    val scheduledDate: String? = null,

    @Column("notes")
    val notes: String? = null,

    @Column("outcome")
    val outcome: String? = null,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now(),

    @Column("updated_at")
    val updatedAt: LocalDateTime = LocalDateTime.now()
)
