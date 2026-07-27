package com.farmerxential.agri.modules.machinelearning.data.entity

import com.farmerxential.agri.core.enums.MLTaskType
import com.farmerxential.agri.core.enums.PredictionStatus
import io.r2dbc.postgresql.codec.Json
import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

@Table("farmer_predictions")
data class FarmerPredictionEntity(
    @Id
    val id: UUID? = null,

    @Column("task_type")
    val taskType: String = MLTaskType.CROP_HEALTH_VULNERABILITY.name,

    @Column("entity_type")
    val entityType: String = "FARMER",

    @Column("entity_id")
    val entityId: String? = null,

    @Column("tenant_id")
    val tenantId: UUID,

    @Column("farmer_id")
    val farmerId: UUID? = null,

    @Column("model_version")
    val modelVersion: String = "v1.0",

    @Column("status")
    val status: String = PredictionStatus.QUEUED.dbValue,

    @Column("result")
    val result: Json? = null,

    @Column("input")
    val input: Json,

    @Column("confidence")
    val confidence: Double? = null,

    @Column("execution_time_ms")
    val executionTimeMs: Int? = null,

    @Column("error_message")
    val errorMessage: String? = null,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now(),

    @Column("updated_at")
    val updatedAt: LocalDateTime = LocalDateTime.now()
)
