package com.farmerxential.agri.modules.alerts.dto

import com.farmerxential.agri.modules.alerts.domain.model.Alert
import com.fasterxml.jackson.annotation.JsonProperty

data class AlertResponse(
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
) {
    companion object {
        fun fromDomain(a: Alert): AlertResponse = AlertResponse(
            id = a.id.toString(),
            regionId = a.regionId?.toString(),
            regionName = a.regionName,
            level = a.level,
            type = a.type,
            title = a.title,
            description = a.description,
            affectedFarmers = a.affectedFarmers,
            affectedHectares = a.affectedHectares,
            crop = a.crop,
            issuedAt = a.issuedAt.toString(),
            expiresAt = a.expiresAt?.toString(),
            status = a.status,
            assignedTo = a.assignedTo?.toString(),
            riskScore = a.riskScore
        )
    }
}
