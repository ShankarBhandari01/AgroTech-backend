package com.farmerxential.agri.modules.users.farms.domain.usecase.impl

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
    private val objectMapper: ObjectMapper
) : FarmService {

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
            regionId = req.regionId?.let { runCatching { UUID.fromString(it) }.getOrNull() },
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
