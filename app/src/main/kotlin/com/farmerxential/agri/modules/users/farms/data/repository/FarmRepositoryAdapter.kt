package com.farmerxential.agri.modules.users.farms.data.repository

import com.farmerxential.agri.modules.users.farms.data.entity.FarmEntity
import com.farmerxential.agri.modules.users.farms.domain.model.Farm
import com.farmerxential.agri.modules.users.farms.domain.port.FarmRepositoryPort
import io.r2dbc.postgresql.codec.Json
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class FarmRepositoryAdapter(
    private val repository: FarmR2dbcRepository
) : FarmRepositoryPort {

    override fun findByFarmerProfileId(farmerProfileId: UUID): Flow<Farm> =
        repository.findByFarmerProfileId(farmerProfileId).map { it.toDomain() }

    override suspend fun findById(id: UUID): Farm? = repository.findById(id)?.toDomain()

    // id is null on a new plot; the DB assigns it via gen_random_uuid(), so R2DBC treats this as an insert.
    override suspend fun create(farm: Farm): Farm = repository.save(farm.copy(id = null).toEntity()).toDomain()

    override suspend fun update(farm: Farm): Farm = repository.save(farm.toEntity()).toDomain()

    override suspend fun deleteByFarmerProfileId(farmerProfileId: UUID) =
        repository.deleteByFarmerProfileId(farmerProfileId)

    private fun FarmEntity.toDomain() = Farm(
        id = id, farmerProfileId = farmerProfileId, tenantId = tenantId, regionId = regionId, farmSize = farmSize,
        latitude = latitude, longitude = longitude, location = location, state = state, lga = lga,
        landTenure = landTenure, farmPhoto = farmPhoto, photoLat = photoLat, photoLng = photoLng,
        photoVerified = photoVerified, crops = crops?.asString(),
        farmCoordinates = farmCoordinates?.asString(), createdAt = createdAt, updatedAt = updatedAt
    )

    private fun Farm.toEntity() = FarmEntity(
        id = id, farmerProfileId = farmerProfileId, tenantId = tenantId, regionId = regionId, farmSize = farmSize,
        latitude = latitude, longitude = longitude, location = location, state = state, lga = lga,
        landTenure = landTenure, farmPhoto = farmPhoto, photoLat = photoLat, photoLng = photoLng,
        photoVerified = photoVerified, crops = crops?.let { Json.of(it) },
        farmCoordinates = farmCoordinates?.let { Json.of(it) }, createdAt = createdAt, updatedAt = updatedAt
    )
}
