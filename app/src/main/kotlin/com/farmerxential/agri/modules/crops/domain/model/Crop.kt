package com.farmerxential.agri.modules.crops.domain.model

import java.time.LocalDateTime
import java.util.UUID

data class Crop(
    val id: UUID?,
    val name: String,
    val createdAt: LocalDateTime
)
