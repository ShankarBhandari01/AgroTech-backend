package com.farmerxential.agri.modules.users.extensionagents.data.entity

import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

@Table("extension_worker_profiles")
data class ExtensionWorkerProfileEntity(
    @Id
    val id: UUID? = null,

    @Column("user_id")
    val userId: UUID,

    @Column("tenant_id")
    val tenantId: UUID,

    @Column("region_id")
    val regionId: UUID,

    @Column("active_cases")
    val activeCases: Int = 0,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now(),

    @Column("updated_at")
    val updatedAt: LocalDateTime = LocalDateTime.now()
)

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
