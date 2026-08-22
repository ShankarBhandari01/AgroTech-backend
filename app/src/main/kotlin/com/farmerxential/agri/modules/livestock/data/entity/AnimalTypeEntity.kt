package com.farmerxential.agri.modules.livestock.data.entity

import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.math.BigDecimal
import java.time.LocalDateTime
import java.util.UUID

@Table("animal_types")
data class AnimalTypeEntity(
    @Id
    val id: UUID? = null,

    @Column("name")
    val name: String,

    @Column("tlu_factor")
    val tluFactor: BigDecimal,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now()
)
