package com.farmerxential.agri.modules.users.farms.data.repository

import com.farmerxential.agri.modules.users.farms.data.entity.FarmEntity
import com.farmerxential.agri.modules.users.farms.data.entity.LivestockAnimalEntity
import com.farmerxential.agri.modules.users.farms.domain.model.Farm
import com.farmerxential.agri.modules.users.farms.domain.model.FeedAffordability
import com.farmerxential.agri.modules.users.farms.domain.model.FishUnit
import com.farmerxential.agri.modules.users.farms.domain.model.LivestockAnimal
import com.farmerxential.agri.modules.users.farms.domain.model.LivestockHolding
import com.farmerxential.agri.modules.users.farms.domain.model.ProductionType
import com.farmerxential.agri.modules.users.farms.domain.port.FarmRepositoryPort
import com.farmerxential.agri.modules.users.farms.dto.response.ProductionUnitRow
import io.r2dbc.postgresql.codec.Json
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.toSet
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * The `farms` row plus its type-specific children, loaded and saved as one thing.
 *
 * Children are written **replace-wise**: delete what is there, insert what was sent. An edit that
 * drops a crop or an animal type has to remove the row, and a merge would silently keep herds the
 * farmer no longer has. The service calls this inside its `@Transactional` block, so a half-written
 * unit never commits.
 */
@Component
class FarmRepositoryAdapter(
    private val repository: FarmR2dbcRepository,
    private val farmCrops: FarmCropR2dbcRepository,
    private val fishUnits: FishUnitR2dbcRepository,
    private val fishSpecies: FishUnitSpeciesR2dbcRepository,
    private val livestockHoldings: LivestockHoldingR2dbcRepository,
    private val livestockAnimals: LivestockAnimalR2dbcRepository
) : FarmRepositoryPort {

    override fun findByFarmerProfileId(farmerProfileId: UUID): Flow<Farm> =
        repository.findByFarmerProfileId(farmerProfileId).map { it.toDomain().withChildren() }

    override suspend fun findById(id: UUID): Farm? = repository.findById(id)?.toDomain()?.withChildren()

    // id is null on a new unit; the DB assigns it via gen_random_uuid(), so R2DBC treats this as an insert.
    override suspend fun create(farm: Farm): Farm =
        repository.save(farm.copy(id = null).toEntity()).toDomain()
            .also { saveChildren(it.id!!, farm) }
            .copy(cropIds = farm.cropIds, fish = farm.fish, livestock = farm.livestock)

    override suspend fun update(farm: Farm): Farm =
        repository.save(farm.toEntity()).toDomain()
            .also { saveChildren(it.id!!, farm) }
            .copy(cropIds = farm.cropIds, fish = farm.fish, livestock = farm.livestock)

    override suspend fun deleteByFarmerProfileId(farmerProfileId: UUID) =
        // The child tables cascade from farms(id), so this stays one statement.
        repository.deleteByFarmerProfileId(farmerProfileId)

    override suspend fun existingCropIds(ids: Collection<UUID>): Set<UUID> =
        if (ids.isEmpty()) emptySet() else farmCrops.existingCropIds(ids).toSet()

    override suspend fun existingAnimalTypeIds(ids: Collection<UUID>): Set<UUID> =
        if (ids.isEmpty()) emptySet() else livestockAnimals.existingAnimalTypeIds(ids).toSet()

    override suspend fun listProductionUnits(
        tenantId: UUID,
        type: String?,
        state: String?,
        lga: String?,
        search: String?,
        limit: Int,
        offset: Int
    ): List<ProductionUnitRow> =
        repository.listProductionUnits(tenantId, type, state, lga, search, limit, offset).toList()

    override suspend fun countProductionUnits(
        tenantId: UUID,
        type: String?,
        state: String?,
        lga: String?,
        search: String?
    ): Long = repository.countProductionUnits(tenantId, type, state, lga, search)

    override suspend fun deleteById(id: UUID) = repository.deleteById(id)

    /**
     * Write the children for [farmId], clearing whatever was there first.
     *
     * Every type's children are cleared, not just the incoming type's, so changing a unit from
     * LIVESTOCK to CROP leaves no herd behind for a later read to find.
     */
    private suspend fun saveChildren(farmId: UUID, farm: Farm) {
        val tenantId = farm.tenantId

        farmCrops.deleteAllByFarmId(farmId)
        fishSpecies.deleteAllByFarmId(farmId)
        livestockAnimals.deleteAllByFarmId(farmId)
        fishUnits.deleteByFarmId(farmId)
        livestockHoldings.deleteByFarmId(farmId)

        farm.cropIds.distinct().forEach { farmCrops.link(farmId, it, tenantId) }

        farm.fish?.let { fish ->
            fishUnits.upsert(
                farmId = farmId,
                tenantId = tenantId,
                cultureSystem = fish.cultureSystem?.name,
                unitCount = fish.unitCount,
                unitSize = fish.unitSize,
                stockingQuantity = fish.stockingQuantity,
                productionStage = fish.productionStage?.name,
                waterSource = fish.waterSource?.name,
                feedType = fish.feedType?.name,
                feedAffordability = fish.feedAffordability.name,
                speciesOther = fish.speciesOther
            )
            // After the parent: fish_unit_species has a foreign key onto fish_units(farm_id).
            fish.species.distinct().forEach { fishSpecies.link(farmId, it.name, tenantId) }
        }

        farm.livestock?.let { holding ->
            livestockHoldings.upsert(
                farmId = farmId,
                tenantId = tenantId,
                housingSystem = holding.housingSystem?.name,
                waterAccess = holding.waterAccess?.name,
                veterinaryAccess = holding.veterinaryAccess?.name,
                recentLossCount = holding.recentLosses?.count,
                recentLossCause = holding.recentLosses?.cause?.name
            )
            holding.animals.forEach { animal ->
                livestockAnimals.save(
                    LivestockAnimalEntity(
                        farmId = farmId,
                        tenantId = tenantId,
                        animalTypeId = animal.animalTypeId,
                        animalCount = animal.count,
                        purpose = animal.purpose?.name,
                        feedType = animal.feedType,
                        feedAffordability = animal.feedAffordability.name
                    )
                )
            }
        }
    }

    /** Load whichever children this unit's type has. A crop plot pays for one query, not five. */
    private suspend fun Farm.withChildren(): Farm {
        val farmId = id ?: return this
        return when (productionType) {
            ProductionType.CROP -> copy(
                cropIds = farmCrops.findAllByFarmId(farmId).toList().map { it.cropId }
            )

            ProductionType.FISH -> copy(
                fish = fishUnits.findByFarmId(farmId)?.let { row ->
                    FishUnit(
                        cultureSystem = row.cultureSystem?.let { FishUnit.CultureSystem.valueOf(it) },
                        unitCount = row.unitCount,
                        unitSize = row.unitSize,
                        species = fishSpecies.findAllByFarmId(farmId).toList()
                            .map { FishUnit.Species.valueOf(it.species) },
                        speciesOther = row.speciesOther,
                        stockingQuantity = row.stockingQuantity,
                        productionStage = row.productionStage?.let { FishUnit.ProductionStage.valueOf(it) },
                        waterSource = row.waterSource?.let { FishUnit.WaterSource.valueOf(it) },
                        feedType = row.feedType?.let { FishUnit.FishFeedType.valueOf(it) },
                        feedAffordability = FeedAffordability.valueOf(row.feedAffordability)
                    )
                }
            )

            ProductionType.LIVESTOCK -> copy(
                livestock = livestockHoldings.findByFarmId(farmId)?.let { row ->
                    LivestockHolding(
                        animals = livestockAnimals.findAllByFarmId(farmId).toList().map { a ->
                            LivestockAnimal(
                                animalTypeId = a.animalTypeId,
                                count = a.animalCount,
                                purpose = a.purpose?.let { LivestockAnimal.Purpose.valueOf(it) },
                                feedType = a.feedType,
                                feedAffordability = FeedAffordability.valueOf(a.feedAffordability)
                            )
                        },
                        housingSystem = row.housingSystem?.let { LivestockHolding.HousingSystem.valueOf(it) },
                        waterAccess = row.waterAccess?.let { LivestockHolding.WaterAccess.valueOf(it) },
                        veterinaryAccess = row.veterinaryAccess
                            ?.let { LivestockHolding.VeterinaryAccess.valueOf(it) },
                        recentLosses = row.recentLossCount?.let {
                            LivestockHolding.RecentLosses(
                                count = it,
                                cause = row.recentLossCause
                                    ?.let { c -> LivestockHolding.LossCause.valueOf(c) }
                                    ?: LivestockHolding.LossCause.UNKNOWN
                            )
                        }
                    )
                }
            )
        }
    }

    private fun FarmEntity.toDomain() = Farm(
        id = id, farmerProfileId = farmerProfileId, tenantId = tenantId, regionId = regionId, farmSize = farmSize,
        latitude = latitude, longitude = longitude, location = location, state = state, lga = lga,
        landTenure = landTenure, farmPhoto = farmPhoto, photoLat = photoLat, photoLng = photoLng,
        photoVerified = photoVerified,
        farmCoordinates = farmCoordinates?.asString(),
        productionType = ProductionType.valueOf(productionType),
        createdAt = createdAt, updatedAt = updatedAt
    )

    private fun Farm.toEntity() = FarmEntity(
        id = id, farmerProfileId = farmerProfileId, tenantId = tenantId, regionId = regionId, farmSize = farmSize,
        latitude = latitude, longitude = longitude, location = location, state = state, lga = lga,
        landTenure = landTenure, farmPhoto = farmPhoto, photoLat = photoLat, photoLng = photoLng,
        photoVerified = photoVerified,
        farmCoordinates = farmCoordinates?.let { Json.of(it) },
        productionType = productionType.name,
        createdAt = createdAt, updatedAt = updatedAt
    )
}
