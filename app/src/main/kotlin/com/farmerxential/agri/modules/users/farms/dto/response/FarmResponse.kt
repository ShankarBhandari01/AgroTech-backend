package com.farmerxential.agri.modules.users.farms.dto.response

import com.farmerxential.agri.modules.users.farms.domain.model.Farm
import java.time.LocalDateTime
import java.util.UUID

/**
 * A single farm plot as the frontend reads it (the "Farms" tab / farm cards). [crops] and
 * [farmCoordinates] stay as raw JSON text — same contract the flat farmer payload used before the
 * split, so the frontend's existing parse logic keeps working. This is also the exact per-element
 * shape emitted by the json_build_object aggregation in FarmerR2dbcRepository, so a farms JSON blob
 * from that query deserializes straight into List<FarmResponse>.
 */
data class FarmResponse(
    val id: UUID?,
    val farmerProfileId: UUID,
    val farmSize: String?,
    val regionId: UUID?,
    val latitude: Double?,
    val longitude: Double?,
    val location: String?,
    val state: String?,
    val lga: String?,
    val landTenure: String?,
    val farmPhoto: String?,
    val photoLat: Double? = null,
    val photoLng: Double? = null,
    val photoVerified: Boolean? = null,
    val crops: String?,
    val farmCoordinates: String?,
    val createdAt: LocalDateTime?,
    val updatedAt: LocalDateTime?
) {
    companion object {
        fun from(farm: Farm): FarmResponse = FarmResponse(
            id = farm.id,
            farmerProfileId = farm.farmerProfileId,
            farmSize = farm.farmSize,
            regionId = farm.regionId,
            latitude = farm.latitude,
            longitude = farm.longitude,
            location = farm.location,
            state = farm.state,
            lga = farm.lga,
            landTenure = farm.landTenure,
            farmPhoto = farm.farmPhoto,
            photoLat = farm.photoLat,
            photoLng = farm.photoLng,
            photoVerified = farm.photoVerified,
            crops = farm.crops,
            farmCoordinates = farm.farmCoordinates,
            createdAt = farm.createdAt,
            updatedAt = farm.updatedAt
        )
    }
}
