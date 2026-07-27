package com.farmerxential.agri.modules.farmers.data.entity

import com.farmerxential.agri.core.enums.FarmerVerificationStatus
import com.fasterxml.jackson.annotation.JsonIgnore
import io.r2dbc.postgresql.codec.Json
import org.springframework.data.annotation.Id
import org.springframework.data.annotation.Transient
import org.springframework.data.domain.Persistable
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

/**
 * Real PK is user_id itself (1:1 with users) — there is no separate farmer_profiles.id column.
 * Because the id is client-assigned (never null), Spring Data R2DBC can't tell insert from
 * update by nullness alone, so this implements [Persistable] with an explicit [isNewProfile]
 * flag — set true only right after constructing a brand-new profile (see
 * FarmerService.createFarmer). It's deliberately NOT a primary-constructor parameter: Spring
 * Data's row mapper binds every persistence-constructor parameter against a column, and a
 * @Transient one fails that binding. Kept as a plain post-construction var instead, which also
 * means rows loaded from the DB (and their .copy()s) correctly default to false/update.
 */
@Table("farmer_profiles")
data class FarmerProfileEntity(
    @Id
    @Column("user_id")
    val userId: UUID,

    @Column("tenant_id")
    val tenantId: UUID,

    @Column("farm_size")
    val farmSize: String? = null,

    @Column("location")
    val location: String? = null,

    @Column("state")
    val state: String? = null,

    @Column("lga")
    val lga: String? = null,

    @Column("latitude")
    val latitude: Double? = null,

    @Column("longitude")
    val longitude: Double? = null,

    @Column("profile_picture")
    val profilePicture: String? = null,

    @Column("region_id")
    val regionId: UUID? = null,

    @Column("nin")
    val nin: String? = null,

    @Column("gender")
    val gender: String? = null,

    @Column("date_of_birth")
    val dateOfBirth: LocalDateTime? = null,

    @Column("household_size")
    val householdSize: Int? = null,

    @Column("dependents")
    val dependents: Int? = null,

    @Column("education_level")
    val educationLevel: String? = null,

    @Column("land_tenure")
    val landTenure: String? = null,

    @Column("farm_photo")
    val farmPhoto: String? = null,

    @Column("crops")
    val crops: Json? = null,

    @Column("income_band")
    val incomeBand: String? = null,

    @Column("shocks_experienced")
    val shocksExperienced: Json? = null,

    @Column("support_received")
    val supportReceived: String? = null,

    @Column("market_access")
    val marketAccess: String? = null,

    @Column("distance_to_market")
    val distanceToMarket: Double? = null,

    @Column("vulnerability_score")
    val vulnerabilityScore: Double? = 0.0,

    @Column("verification_status")
    val verificationStatus: String = FarmerVerificationStatus.PENDING.name,

    @Column("rejection_reason")
    val rejectionReason: String? = null,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now(),

    @Column("updated_at")
    val updatedAt: LocalDateTime = LocalDateTime.now()
) : Persistable<UUID> {
    @Transient
    @JsonIgnore
    var isNewProfile: Boolean = false

    @JsonIgnore
    override fun getId(): UUID = userId

    @JsonIgnore
    override fun isNew(): Boolean = isNewProfile
}
