package com.farmerxential.agri.modules.machinelearning.domain.model

import com.farmerxential.agri.core.enums.MLTaskType
import com.farmerxential.agri.core.enums.PredictionStatus
import io.r2dbc.postgresql.codec.Json
import java.time.LocalDateTime
import java.util.UUID

/**
 * [input]/[result] deliberately stay as the R2DBC [Json] wrapper rather than a raw String —
 * unlike other modules' JSON columns, this one is read directly by a presentation-layer DTO
 * ([com.farmerxential.agri.modules.machinelearning.dto.response.PredictionStatusResponse]) that
 * relies on Json's own Jackson serialization to embed the object structure verbatim; converting
 * to String here would make Jackson re-escape it as a JSON string literal instead, a real
 * wire-format change. Json behaves as an immutable value type in practice, so this is a narrow,
 * deliberate exception rather than a genuine persistence-layer leak.
 */
data class FarmerPrediction(
    val id: UUID? = null,
    val taskType: String = MLTaskType.CROP_HEALTH_VULNERABILITY.name,
    val entityType: String = "FARMER",
    val entityId: String? = null,
    val tenantId: UUID,
    val farmerId: UUID? = null,
    val modelVersion: String = "v1.0",
    val status: String = PredictionStatus.QUEUED.dbValue,
    val result: Json? = null,
    val input: Json,
    val confidence: Double? = null,
    val executionTimeMs: Int? = null,
    val errorMessage: String? = null,
    val createdAt: LocalDateTime = LocalDateTime.now(),
    val updatedAt: LocalDateTime = LocalDateTime.now()
)
