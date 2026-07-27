package com.farmerxential.agri.modules.specialties.domain.model

import java.time.LocalDateTime
import java.util.UUID

data class Specialty(
    val id: UUID?,
    val name: String,
    val description: String?,
    val createdAt: LocalDateTime
)
