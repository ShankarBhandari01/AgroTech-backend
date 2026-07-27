package com.farmerxential.agri.modules.crops.data.entity

import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

@Table("crops")
data class CropEntity(
    @Id
    val id: UUID? = null,

    @Column("name")
    val name: String,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now()
)
