package com.farmerxential.agri.modules.users.extensionagents.data.entity

import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

/** Composite PK (worker_id, specialty_id) — no separate id column, same pattern as UserRoleEntity. */
@Table("extension_worker_specialties")
data class ExtensionWorkerSpecialtyEntity(
    @Column("worker_id")
    val workerId: UUID,

    @Column("specialty_id")
    val specialtyId: UUID,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now()
)
