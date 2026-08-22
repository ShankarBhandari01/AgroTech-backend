package com.farmerxential.agri.modules.users.farms.data.entity

import com.farmerxential.agri.modules.users.farms.domain.model.ProductionType
import io.r2dbc.postgresql.codec.Json
import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

/**
 * R2DBC row for the `farms` table (see V14 migration). Unlike FarmerProfileEntity, the PK is a
 * DB-generated UUID (gen_random_uuid()), so id-nullness cleanly distinguishes insert from update —
 * no Persistable/isNew flag needed. JSONB columns use [Json] directly per the project rule in
 * R2dbcCustomConversionsConfig (no blanket String->Json converter); conversion to/from raw text
 * happens at the adapter boundary.
 */
@Table("farms")
data class FarmEntity(
    @Id
    val id: UUID? = null,

    @Column("farmer_profile_id")
    val farmerProfileId: UUID,

    @Column("tenant_id")
    val tenantId: UUID,

    @Column("region_id")
    val regionId: UUID? = null,

    @Column("farm_size")
    val farmSize: String? = null,

    @Column("latitude")
    val latitude: Double? = null,

    @Column("longitude")
    val longitude: Double? = null,

    @Column("location")
    val location: String? = null,

    @Column("state")
    val state: String? = null,

    @Column("lga")
    val lga: String? = null,

    @Column("land_tenure")
    val landTenure: String? = null,

    @Column("farm_photo")
    val farmPhoto: String? = null,

    @Column("photo_lat")
    val photoLat: Double? = null,

    @Column("photo_lng")
    val photoLng: Double? = null,

    @Column("photo_verified")
    val photoVerified: Boolean? = null,

    @Column("farm_coordinates")
    val farmCoordinates: Json? = null,

    @Column("production_type")
    val productionType: String = ProductionType.CROP.name,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now(),

    @Column("updated_at")
    val updatedAt: LocalDateTime = LocalDateTime.now()
)
