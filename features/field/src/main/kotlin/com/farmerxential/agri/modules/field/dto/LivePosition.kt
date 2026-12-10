package com.farmerxential.agri.modules.field.dto

data class LivePosition(
    val userId: String,
    val latitude: Double,
    val longitude: Double,
    val accuracyM: Float?,
    val batteryPct: Short?,
    val recordedAt: String
)
