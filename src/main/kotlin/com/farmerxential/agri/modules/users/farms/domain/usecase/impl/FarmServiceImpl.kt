package com.farmerxential.agri.modules.users.farms.domain.usecase.impl

import com.farmerxential.agri.modules.regions.domain.port.RegionRepositoryPort
import com.farmerxential.agri.modules.users.farms.domain.model.Farm
import com.farmerxential.agri.modules.users.farms.domain.port.FarmRepositoryPort
import com.farmerxential.agri.modules.users.farms.domain.usecase.FarmService
import com.farmerxential.agri.modules.users.farms.dto.request.FarmRequest
import com.farmerxential.agri.modules.users.farms.dto.response.FarmResponse
import com.fasterxml.jackson.databind.ObjectMapper
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime
import java.util.UUID

@Service
class FarmServiceImpl(
    private val farmRepository: FarmRepositoryPort,
    private val regionRepository: RegionRepositoryPort,
    private val objectMapper: ObjectMapper
) : FarmService {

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

    @Transactional
    override suspend fun saveFarmsForFarmer(
        farmerProfileId: UUID,
        tenantId: UUID,
        farms: List<FarmRequest>
    ): List<Farm> = farms.map { req ->
        val existingId = req.id?.let { runCatching { UUID.fromString(it) }.getOrNull() }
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
            // JSONB columns: serialize to valid JSON text (adapter wraps as Json.of(...)).
            crops = req.crops?.let { objectMapper.writeValueAsString(it) },
            farmCoordinates = req.farmCoordinates?.let { objectMapper.writeValueAsString(it) },
            updatedAt = LocalDateTime.now()
        )
        if (existingId != null) farmRepository.update(farm) else farmRepository.create(farm)
    }
}
