package com.farmerxential.agri.core.enums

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
