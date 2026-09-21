package com.farmerxential.agri.modules.users.farms.dto.response

import com.farmerxential.agri.modules.users.farms.domain.model.Farm
import com.farmerxential.agri.modules.users.farms.domain.model.FishUnit
import com.farmerxential.agri.modules.users.farms.domain.model.LivestockHolding
import com.farmerxential.agri.modules.users.farms.domain.model.ProductionType
import java.time.LocalDateTime
import java.util.UUID

/**
 * A single production unit as the frontend reads it (the "Farms" tab / farm cards). [details] and
 * [farmCoordinates] stay as raw JSON text — the same shape the flat farmer payload used, so the
 * frontend's existing parse logic keeps working. This is also the exact per-element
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
    val farmCoordinates: String?,
    // Defaulted so a farms blob captured before V47 (or any caller that omits them) still
    // deserializes — the same reason the column itself defaults to CROP.
    val productionType: String = ProductionType.CROP.name,
    val cropIds: List<UUID> = emptyList(),
    val fish: FishUnit? = null,
    val livestock: LivestockHolding? = null,
    val createdAt: LocalDateTime?,
    val updatedAt: LocalDateTime?
) {
    companion object {
        /**
         * [photoGps] is the photo's EXIF position, read from the media row rather than the farm —
         * farms.photo_lat/photo_lng were dropped in V55 because uploaded_media already held them
         * against the same key. Null when there is no photo, or it carried no GPS.
         */
        fun from(farm: Farm, photoGps: Pair<Double, Double>? = null): FarmResponse = FarmResponse(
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
            photoLat = photoGps?.first,
            photoLng = photoGps?.second,
            photoVerified = farm.photoVerified,
            farmCoordinates = farm.farmCoordinates,
            productionType = farm.productionType.name,
            cropIds = farm.cropIds,
            fish = farm.fish,
            livestock = farm.livestock,
            createdAt = farm.createdAt,
            updatedAt = farm.updatedAt
        )
    }
}
