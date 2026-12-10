package com.farmerxential.agri.modules.roles.domain.model

import java.time.LocalDateTime
import java.util.UUID

data class Permission(
    val id: UUID? = null,
    val name: String,
    val description: String? = null,
    val createdAt: LocalDateTime = LocalDateTime.now()
)
