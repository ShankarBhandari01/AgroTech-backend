package com.farmerxential.agri.modules.users.farms.domain.usecase.impl

import com.farmerxential.agri.core.utils.GeoUtils
import com.farmerxential.agri.modules.media.domain.usecase.MediaService
import com.farmerxential.agri.modules.regions.domain.port.RegionRepositoryPort
import com.farmerxential.agri.modules.users.farms.domain.model.Farm
import com.farmerxential.agri.modules.users.farms.domain.model.ProductionType
import com.farmerxential.agri.modules.users.farms.domain.port.FarmRepositoryPort
import com.farmerxential.agri.modules.users.farms.domain.usecase.FarmService
import com.farmerxential.agri.modules.users.farms.dto.request.FarmRequest
import com.farmerxential.agri.modules.users.farms.dto.response.FarmResponse
import com.fasterxml.jackson.databind.ObjectMapper
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException
import java.time.LocalDateTime
import java.util.UUID

@Service
class FarmServiceImpl(
    private val farmRepository: FarmRepositoryPort,
    private val regionRepository: RegionRepositoryPort,
    private val mediaService: MediaService,
    private val objectMapper: ObjectMapper
) : FarmService {

    /**
     * Adopt a plot's uploaded photo (if any) and verify its location: promote the staged file, then
     * check the photo's server-extracted EXIF GPS against the mapped boundary. Returns a triple of
     * (photoLat, photoLng, verified) — verified is null when the photo carries no GPS or no usable
     * boundary was drawn (unknown), true/false otherwise. A farmPhoto that isn't an upload key (e.g. a
     * legacy URL) simply promotes to nothing and yields nulls, keeping old data working.
     */
    private suspend fun resolvePhotoVerification(req: FarmRequest): Triple<Double?, Double?, Boolean?> {
        val media = mediaService.promote(req.farmPhoto) ?: return Triple(null, null, null)
        val lat = media.exifLat
        val lng = media.exifLng
        if (lat == null || lng == null) return Triple(null, null, null)
        val polygon = req.farmCoordinates?.mapNotNull { p ->
            val plat = p["lat"] ?: p["latitude"]
            val plng = p["lng"] ?: p["longitude"]
            if (plat != null && plng != null) plat to plng else null
        } ?: emptyList()
        val verified = if (polygon.size >= 3) GeoUtils.pointInPolygon(lat, lng, polygon) else null
        return Triple(lat, lng, verified)
    }

    /**
     * Resolve a farm's region: use an explicit regionId if the client sent one, otherwise DERIVE it
     * from the farm's state. Regions are the 37 Nigerian states/FCT, named "<State> State" (and
     * "Federal Capital Territory"), while the form sends the bare state ("Kaduna", "FCT") — so we
     * normalise before the (case-insensitive) name lookup. Returns null only if the state is blank
     * or unmatched (e.g. a future non-state region), leaving region_id null rather than guessing.
     */
    private suspend fun resolveRegionId(req: FarmRequest): UUID? {
        req.regionId?.let { runCatching { UUID.fromString(it) }.getOrNull() }?.let { return it }
        val state = req.state?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val candidate = when {
            state.equals("FCT", ignoreCase = true) || state.equals("Abuja", ignoreCase = true) -> "Federal Capital Territory"
            state.endsWith(" State", ignoreCase = true) -> state
            else -> "$state State"
        }
        return regionRepository.findByName(candidate)?.id ?: regionRepository.findByName(state)?.id
    }

    override suspend fun listFarmsForFarmer(farmerProfileId: UUID): List<FarmResponse> =
        farmRepository.findByFarmerProfileId(farmerProfileId).map { FarmResponse.from(it) }.toList()

    /**
     * Resolve a plot's production type, or refuse the whole request.
     *
     * Absent means CROP — every payload written before ponds existed is a crop plot, and defaulting
     * here is what keeps those callers working without a version flag.
     */
    private fun resolveProductionType(req: FarmRequest): ProductionType {
        val raw = req.productionType ?: return ProductionType.CROP
        return runCatching { ProductionType.valueOf(raw.uppercase()) }.getOrElse {
            throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Unknown production type '$raw'. Expected CROP, FISH or LIVESTOCK"
            )
        }
    }

    /**
     * The payload must match the type it claims to be.
     *
     * The database cannot catch this one: `fish_units` and `livestock_holdings` are separate tables,
     * so a unit typed CROP that arrives carrying a pond would simply write nothing and look like a
     * successful registration of an empty plot. Refusing it here is the only place it shows up.
     */
    private fun requireTypeMatchesPayload(req: FarmRequest, type: ProductionType) {
        fun refuse(what: String): Nothing = throw ResponseStatusException(
            HttpStatus.BAD_REQUEST, "A $type unit must not carry `$what`"
        )
        if (type != ProductionType.FISH && req.fish != null) refuse("fish")
        if (type != ProductionType.LIVESTOCK && req.livestock != null) refuse("livestock")
        if (type != ProductionType.CROP && !req.cropIds.isNullOrEmpty()) refuse("cropIds")

        // Feed is the framework's strongest early distress signal (§3.4, §4.3), so a pond or a herd
        // with nothing recorded is a registration nobody can score. Crops stay optional: a plot whose
        // crops have not been captured yet is an ordinary mid-registration state.
        if (type == ProductionType.FISH && req.fish == null) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "A FISH unit needs `fish`")
        }
        if (type == ProductionType.LIVESTOCK && req.livestock == null) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "A LIVESTOCK unit needs `livestock`")
        }
    }

    /**
     * Every crop id must be a real crop.
     *
     * Without this the foreign key still refuses the row, but as a DataIntegrityViolationException
     * that reaches the caller as a 500 naming a constraint. One query turns that into a 400 naming
     * the id they sent.
     */
    private suspend fun requireKnownCrops(farms: List<FarmRequest>) {
        val requested = farms.flatMap { it.cropIds.orEmpty() }.toSet()
        if (requested.isEmpty()) return
        val unknown = requested - farmRepository.existingCropIds(requested)
        if (unknown.isNotEmpty()) {
            throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Unknown crop id(s): ${unknown.joinToString()}. Use the ids from GET /admin-dashboard/crops"
            )
        }
    }

    @Transactional
    override suspend fun saveFarmsForFarmer(
        farmerProfileId: UUID,
        tenantId: UUID,
        farms: List<FarmRequest>
    ): List<Farm> {
        // Validate the whole batch before writing any of it. A bad third plot must not leave the
        // first two persisted — the transaction would undo them, but then the error a caller reads
        // is about whichever insert ran last rather than about the plot that was actually wrong.
        val typed = farms.map { req ->
            val productionType = resolveProductionType(req)
            requireTypeMatchesPayload(req, productionType)
            req to productionType
        }
        requireKnownCrops(farms)

        return typed.map { (req, productionType) ->
        val existingId = req.id?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        val (photoLat, photoLng, photoVerified) = resolvePhotoVerification(req)
        val farm = Farm(
            id = existingId,
            farmerProfileId = farmerProfileId,
            tenantId = tenantId,
            regionId = resolveRegionId(req),
            farmSize = req.farmSize,
            latitude = req.latitude,
            longitude = req.longitude,
            location = req.location,
            state = req.state,
            lga = req.lga,
            landTenure = req.landTenure,
            farmPhoto = req.farmPhoto,
            photoLat = photoLat,
            photoLng = photoLng,
            photoVerified = photoVerified,
            // JSONB columns: serialize to valid JSON text (adapter wraps as Json.of(...)).
            farmCoordinates = req.farmCoordinates?.let { objectMapper.writeValueAsString(it) },
            productionType = productionType,
            // The adapter writes these to their own tables inside this transaction.
            cropIds = req.cropIds.orEmpty(),
            fish = req.fish,
            livestock = req.livestock,
            updatedAt = LocalDateTime.now()
        )
            if (existingId != null) farmRepository.update(farm) else farmRepository.create(farm)
        }
    }
}
