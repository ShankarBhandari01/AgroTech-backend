package com.farmerxential.agri.modules.dashboard.dto.response

import com.fasterxml.jackson.annotation.JsonProperty

/**
 * One-shot dashboard payload: everything the landing dashboard renders, composed server-side from
 * the existing per-widget use cases so the frontend makes a single request instead of ~5. Keeps the
 * composition in the application layer (testable, and able to include non-DB sources like the static
 * weather summary) rather than a monolithic Postgres function.
 */
data class DashboardOverview(
    @get:JsonProperty("stats") val stats: DashboardStats,
    @get:JsonProperty("alerts") val alerts: List<ActiveAlertItem>,
    @get:JsonProperty("crop_health") val cropHealth: CropHealthMetrics,
    @get:JsonProperty("interventions") val interventions: List<InterventionItem>,
    @get:JsonProperty("weather_today") val weatherToday: TodayWeatherSummary
)
