package com.farmerxential.agri.modules.users.extensionagents.domain.model

import java.time.LocalDateTime
import java.util.UUID

data class ExtensionWorker(
    val id: UUID? = null,
    val userId: UUID,
    val tenantId: UUID,
    val regionId: UUID,
    val activeCases: Int = 0,
    val createdAt: LocalDateTime = LocalDateTime.now(),
    val updatedAt: LocalDateTime = LocalDateTime.now()
)
