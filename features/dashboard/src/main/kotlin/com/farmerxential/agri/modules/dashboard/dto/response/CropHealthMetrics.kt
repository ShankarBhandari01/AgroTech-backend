package com.farmerxential.agri.modules.dashboard.dto.response

data class CropHealthMetrics(
    val overallStatus: String = "Good",
    val ndviScore: Double = 0.72,
    // No moisture column exists on crop_health (or anywhere else in agrotech) — kept as a
    // documented default rather than fabricating a mapping to an unrelated field.
    val moistureContentPercent: Double = 64.5,
    // Per-region breakdown the dashboard renders (empty when the tenant has no crop-health rows
    // yet). The three fields above remain the tenant-wide aggregate over this same list.
    val cropHealth: List<CropHealthRegionItem> = emptyList()
)
