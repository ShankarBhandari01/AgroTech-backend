package com.farmerxential.agri.modules.roles.domain.model

import java.time.LocalDateTime
import java.util.UUID

/** name is globally unique in practice — every role is created under the single platform-owner tenant. */
data class Role(
    val id: UUID? = null,
    val tenantId: UUID,
    val name: String,
    val description: String? = null,
    val createdAt: LocalDateTime = LocalDateTime.now()
)
