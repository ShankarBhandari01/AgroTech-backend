package com.farmerxential.agri.modules.users.farms.domain.usecase.impl

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.utils.GeoUtils
import com.farmerxential.agri.modules.media.domain.usecase.MediaService
import com.farmerxential.agri.modules.regions.domain.port.RegionRepositoryPort
import com.farmerxential.agri.modules.users.farms.domain.model.Farm
import com.farmerxential.agri.modules.users.farms.domain.model.ProductionType
import com.farmerxential.agri.modules.users.farms.domain.port.FarmRepositoryPort
import com.farmerxential.agri.modules.media.domain.model.MediaOwner
import com.farmerxential.agri.modules.users.farms.domain.usecase.FarmService
import com.farmerxential.agri.modules.users.farms.dto.request.FarmRequest
import com.farmerxential.agri.modules.users.farms.dto.response.FarmResponse
import com.farmerxential.agri.modules.users.farms.dto.response.ProductionUnitRow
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
     * check the photo's server-extracted EXIF GPS against the mapped boundary.
     *
     * Returns the verdict only. The coordinates used to be stored alongside it and are not any more
     * (V55) — uploaded_media holds them against the same key, and two copies of one fact drift. The
     * VERDICT is kept because it is not a copy: it records the answer against the boundary as drawn
     * at capture, which recomputing later against an edited boundary would silently change.
     *
     * Null means unknown — no photo, no GPS on it, or no usable boundary drawn — as distinct from
     * false. A farmPhoto that isn't an upload key (e.g. a legacy URL) promotes to nothing and yields
     * null, keeping old data working.
     */
    private suspend fun resolvePhotoVerification(req: FarmRequest, farmerProfileId: UUID): Boolean? {
        // Attributed to the FARMER, not the plot — see MediaOwner. A farm photo reused across two
        // farmers is the fraud; the same photo on two of one farmer's own fields is not.
        val media = mediaService.promote(req.farmPhoto, MediaOwner.USER, farmerProfileId)
            ?: return null
        val lat = media.exifLat ?: return null
        val lng = media.exifLng ?: return null
        val polygon = req.farmCoordinates?.mapNotNull { p ->
            val plat = p["lat"] ?: p["latitude"]
            val plng = p["lng"] ?: p["longitude"]
            if (plat != null && plng != null) plat to plng else null
        } ?: emptyList()
        return if (polygon.size >= 3) GeoUtils.pointInPolygon(lat, lng, polygon) else null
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

    override suspend fun listFarmsForFarmer(farmerProfileId: UUID): List<FarmResponse> {
        val farms = farmRepository.findByFarmerProfileId(farmerProfileId).toList()
        // The photo's position comes from the media row it is stored against, not from the farm.
        // Resolved for the whole set at once so a farmer with several plots costs one pass.
        val gps = mediaService.gpsFor(farms.mapNotNull { it.farmPhoto })
        return farms.map { FarmResponse.from(it, it.farmPhoto?.let { key -> gps[key] }) }
    }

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

    /**
     * Every animal type must be one the catalogue knows.
     *
     * Same reasoning as [requireKnownCrops], with more at stake: an animal type carries the TLU
     * factor the score weighs a herd with, so an id that resolves to nothing is a herd the model
     * cannot weigh at all.
     */
    private suspend fun requireKnownAnimalTypes(farms: List<FarmRequest>) {
        val requested = farms.flatMap { it.livestock?.animals.orEmpty().map { a -> a.animalTypeId } }.toSet()
        if (requested.isEmpty()) return
        val unknown = requested - farmRepository.existingAnimalTypeIds(requested)
        if (unknown.isNotEmpty()) {
            throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Unknown animal type id(s): ${unknown.joinToString()}. " +
                    "Use the ids from GET /admin-dashboard/animal-types"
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
        requireKnownAnimalTypes(farms)

        return typed.map { (req, productionType) ->
        val existingId = req.id?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        val photoVerified = resolvePhotoVerification(req, farmerProfileId)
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

    // ---- the admin production-unit workspace ---------------------------------------------------

    override suspend fun listProductionUnits(
        tenantId: UUID,
        type: String?,
        state: String?,
        lga: String?,
        search: String?,
        page: Int,
        limit: Int
    ): PagedResponse<ProductionUnitRow> {
        // A type the enum does not know would silently match nothing and look like "no fish farms
        // registered", which is the wrong thing for an admin to conclude.
        type?.let {
            runCatching { ProductionType.valueOf(it.uppercase()) }.getOrElse {
                throw ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Unknown production type '$type'. Expected CROP, FISH or LIVESTOCK"
                )
            }
        }
        val safePage = maxOf(page, 1)
        val safeLimit = limit.coerceIn(1, 200)
        val offset = (safePage - 1) * safeLimit
        val normalisedType = type?.uppercase()

        return PagedResponse(
            data = farmRepository.listProductionUnits(
                tenantId, normalisedType, state, lga, search?.trim()?.ifEmpty { null }, safeLimit, offset
            ),
            page = safePage,
            limit = safeLimit,
            total = farmRepository.countProductionUnits(
                tenantId, normalisedType, state, lga, search?.trim()?.ifEmpty { null }
            )
        )
    }

    override suspend fun getProductionUnit(tenantId: UUID, id: UUID): FarmResponse =
        FarmResponse.from(requireOwned(tenantId, id))

    @Transactional
    override suspend fun updateProductionUnit(tenantId: UUID, id: UUID, request: FarmRequest): FarmResponse {
        val existing = requireOwned(tenantId, id)
        // Routed through the same method registration uses, with the id forced to this unit: the
        // type/payload pairing and the crop-id check are validated in exactly one place, so the admin
        // edit path cannot drift from the registration one.
        val saved = saveFarmsForFarmer(
            existing.farmerProfileId,
            tenantId,
            listOf(request.copy(id = id.toString()))
        )
        return FarmResponse.from(saved.single())
    }

    @Transactional
    override suspend fun deleteProductionUnit(tenantId: UUID, id: UUID) {
        requireOwned(tenantId, id)
        // farms cascades into farm_crops, fish_units, fish_unit_species, livestock_holdings and
        // livestock_animals, so the unit and everything captured about it go together.
        farmRepository.deleteById(id)
    }

    /**
     * The unit, or 404.
     *
     * A unit belonging to another tenant is 404 and not 403: RLS already makes it unreadable, and
     * telling an admin that some id exists elsewhere is information they have no claim to.
     */
    private suspend fun requireOwned(tenantId: UUID, id: UUID): Farm {
        val farm = farmRepository.findById(id)
        if (farm == null || farm.tenantId != tenantId) {
            throw ResponseStatusException(HttpStatus.NOT_FOUND, "No such production unit")
        }
        return farm
    }
}
