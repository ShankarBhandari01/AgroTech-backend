package com.farmerxential.agri.modules.interventions.domain.model

import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

data class Intervention(
    val id: UUID? = null,
    val tenantId: UUID? = null,
    val title: String,
    val regionId: UUID? = null,
    val extensionWorkerId: UUID? = null,
    val type: String,
    val status: InterventionStatus = InterventionStatus.PENDING,
    val scheduledDate: LocalDate? = null,
    val notes: String? = null,
    val outcome: String? = null,
    val createdAt: LocalDateTime = LocalDateTime.now(),
    val updatedAt: LocalDateTime = LocalDateTime.now()
)
