package com.farmerxential.agri.modules.dashboard.dto.response

import com.fasterxml.jackson.annotation.JsonProperty

/**
 * A dashboard alert, shaped to the frontend `AlertBrief` type (AlertCard / DashboardAlertsInterventions
 * section read snake_case `level`/`status`/`region_name`/`affected_*`/…). Field names are pinned
 * with @JsonProperty because the rest of the API is camelCase — there's no global snake_case
 * strategy (see CropHealthRegionItem for the same pattern). Previously this was a 5-field demo
 * shape (alertType/severity/message/location) that the frontend couldn't render.
 */
data class ActiveAlertItem(
    @get:JsonProperty("id") val id: String,
    @get:JsonProperty("region_id") val regionId: String?,
    @get:JsonProperty("region_name") val regionName: String?,
    @get:JsonProperty("level") val level: String,
    @get:JsonProperty("type") val type: String,
    @get:JsonProperty("title") val title: String,
    @get:JsonProperty("description") val description: String?,
    @get:JsonProperty("affected_farmers") val affectedFarmers: Int,
    @get:JsonProperty("affected_hectares") val affectedHectares: Double,
    @get:JsonProperty("crop") val crop: String?,
    @get:JsonProperty("issued_at") val issuedAt: String,
    @get:JsonProperty("expires_at") val expiresAt: String?,
    @get:JsonProperty("status") val status: String,
    @get:JsonProperty("assigned_to") val assignedTo: String?,
    @get:JsonProperty("risk_score") val riskScore: Double
)
