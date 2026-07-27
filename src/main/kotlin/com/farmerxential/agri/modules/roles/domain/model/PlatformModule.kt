package com.farmerxential.agri.modules.roles.domain.model

import java.time.LocalDateTime
import java.util.UUID

/** Named PlatformModule (not "Module") to avoid ambiguity with java.lang.Module and the clean-architecture "module" folders. */
data class PlatformModule(
    val id: UUID? = null,
    val name: String,
    val description: String? = null,
    val tenantId: UUID,
    val createdAt: LocalDateTime = LocalDateTime.now(),
    val updatedAt: LocalDateTime = LocalDateTime.now()
)
