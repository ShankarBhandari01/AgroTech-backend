package com.farmerxential.agri.core.enums

/** dbValue mirrors the real, lowercase farmer_predictions.status values already in agrotech. */
enum class PredictionStatus(val dbValue: String) {
    QUEUED("queued"),
    RUNNING("running"),
    COMPLETED("completed"),
    FAILED("failed")
}

enum class MLTaskType {
    FARMER_RISK,
    COLDSTART_COORDINATES,
    SATELLITE_SPECTRAL,
    YIELD_FORECAST,
    // Real historical values already present in agrotech.farmer_predictions.task_type.
    CROP_HEALTH_VULNERABILITY,
    FARMER_CROP_VULNERABILITY,
    // System-wide crop-health inference (GET /ml/crop-health) — not farmer-scoped, matches Nest's
    // PredictUseCase.executeCropHealth() literal taskType string.
    CROP_HEALTH
}
