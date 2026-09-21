package com.farmerxential.agri.modules.users.farmers.data.entity

import io.r2dbc.postgresql.codec.Json
import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

@Table("farmers_ml_profiles")
data class FarmersMlProfileEntity(
    @Id
    val id: UUID? = null,

    @Column("farmer_id")
    val farmerId: UUID,

    @Column("household_size")
    val householdSize: Int = 0,

    @Column("household_max_education")
    val householdMaxEducation: Int = 0,

    @Column("head_gender")
    val headGender: Int = 0,

    @Column("dependency_ratio")
    val dependencyRatio: Float = 0f,

    @Column("farming_experience_years")
    val farmingExperienceYears: Int = 0,

    @Column("has_extension_access")
    val hasExtensionAccess: Boolean = false,

    @Column("received_assistance")
    val receivedAssistance: Boolean = false,

    @Column("used_fertilizer")
    val usedFertilizer: Boolean = false,

    @Column("received_credit")
    val receivedCredit: Boolean = false,

    @Column("has_veterinary_access")
    val hasVeterinaryAccess: Boolean = false,

    @Column("asset_score")
    val assetScore: Float = 0f,

    @Column("digital_access_score")
    val digitalAccessScore: Float = 0f,

    @Column("market_access_score")
    val marketAccessScore: Float = 0f,

    @Column("transport_cost")
    val transportCost: Float = 0f,

    @Column("yield_value")
    val yieldValue: Float = 0f,

    @Column("postharvest_activity_score")
    val postharvestActivityScore: Float = 0f,

    @Column("shock_level")
    val shockLevel: Int = 0,

    @Column("livestock_units")
    val livestockUnits: Int = 0,

    @Column("metadata")
    val metadata: Json? = null,

    @Column("survey_version")
    val surveyVersion: Int = 1,

    @Column("last_surveyed_at")
    val lastSurveyedAt: LocalDateTime? = null,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now(),

    @Column("updated_at")
    val updatedAt: LocalDateTime = LocalDateTime.now()
)
