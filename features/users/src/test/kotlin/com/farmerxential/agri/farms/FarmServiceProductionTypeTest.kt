package com.farmerxential.agri.farms

import com.farmerxential.agri.modules.media.domain.usecase.MediaService
import com.farmerxential.agri.modules.regions.domain.port.RegionRepositoryPort
import com.farmerxential.agri.modules.users.farms.domain.model.Farm
import com.farmerxential.agri.modules.users.farms.domain.model.FeedAffordability
import com.farmerxential.agri.modules.users.farms.domain.model.FishUnit
import com.farmerxential.agri.modules.users.farms.domain.model.LivestockAnimal
import com.farmerxential.agri.modules.users.farms.domain.model.LivestockHolding
import com.farmerxential.agri.modules.users.farms.domain.model.ProductionType
import com.farmerxential.agri.modules.users.farms.domain.port.FarmRepositoryPort
import com.farmerxential.agri.modules.users.farms.domain.usecase.impl.FarmServiceImpl
import com.farmerxential.agri.modules.users.farms.dto.request.FarmRequest
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

/**
 * Validation lives in this service, not in SubmitGuards, because RegisterUserUseCase and
 * UsersServiceImpl both route through saveFarmsForFarmer. A guard in the registration path only
 * would leave the edit path accepting anything.
 *
 * What the database cannot catch is the pairing: `fish_units` and `livestock_holdings` are separate
 * tables, so a unit typed CROP carrying a pond would write nothing at all and look like a successful
 * registration of an empty plot.
 */
class FarmServiceProductionTypeTest {

    private val farmRepository = mockk<FarmRepositoryPort>()
    private val regionRepository = mockk<RegionRepositoryPort>()
    private val mediaService = mockk<MediaService>()
    private val service = FarmServiceImpl(
        farmRepository, regionRepository, mediaService, jacksonObjectMapper()
    )

    private val farmerId = UUID.randomUUID()
    private val tenantId = UUID.randomUUID()
    private val maize = UUID.randomUUID()
    private val goatType = UUID.randomUUID()

    private val pond = FishUnit(
        cultureSystem = FishUnit.CultureSystem.EARTHEN_POND,
        unitCount = 2,
        species = listOf(FishUnit.Species.CATFISH),
        feedAffordability = FeedAffordability.CANNOT
    )

    private val herd = LivestockHolding(
        animals = listOf(
            LivestockAnimal(
                animalTypeId = goatType,
                count = 12,
                feedAffordability = FeedAffordability.STRUGGLING
            )
        ),
        veterinaryAccess = LivestockHolding.VeterinaryAccess.NONE
    )

    @BeforeEach
    fun setUp() {
        coEvery { mediaService.promote(any(), any(), any()) } returns null
        coEvery { regionRepository.findByName(any()) } returns null
        coEvery { farmRepository.existingCropIds(any()) } answers { firstArg<Collection<UUID>>().toSet() }
        coEvery { farmRepository.existingAnimalTypeIds(any()) } answers { firstArg<Collection<UUID>>().toSet() }
    }

    @Test
    fun `a pond is stored as a FISH unit carrying its typed capture set`() = runTest {
        val saved = slot<Farm>()
        coEvery { farmRepository.create(capture(saved)) } answers { saved.captured }

        service.saveFarmsForFarmer(farmerId, tenantId, listOf(
            FarmRequest(productionType = "FISH", location = "Creek road", fish = pond)
        ))

        assertThat(saved.captured.productionType).isEqualTo(ProductionType.FISH)
        assertThat(saved.captured.fish?.feedAffordability).isEqualTo(FeedAffordability.CANNOT)
        assertThat(saved.captured.fish?.species).containsExactly(FishUnit.Species.CATFISH)
    }

    @Test
    fun `a herd keeps a count and a feed answer per animal type`() = runTest {
        val saved = slot<Farm>()
        coEvery { farmRepository.create(capture(saved)) } answers { saved.captured }

        service.saveFarmsForFarmer(farmerId, tenantId, listOf(
            FarmRequest(productionType = "LIVESTOCK", livestock = herd)
        ))

        assertThat(saved.captured.livestock?.animals).singleElement().satisfies({
            assertThat(it.animalTypeId).isEqualTo(goatType)
            assertThat(it.count).isEqualTo(12)
            assertThat(it.feedAffordability).isEqualTo(FeedAffordability.STRUGGLING)
        })
    }

    @Test
    fun `a request that omits the type is still a crop plot`() = runTest {
        val saved = slot<Farm>()
        coEvery { farmRepository.create(capture(saved)) } answers { saved.captured }

        service.saveFarmsForFarmer(farmerId, tenantId, listOf(FarmRequest(farmSize = "2 ha")))

        assertThat(saved.captured.productionType).isEqualTo(ProductionType.CROP)
        assertThat(saved.captured.cropIds).isEmpty()
        assertThat(saved.captured.fish).isNull()
    }

    @Test
    fun `a crop plot's crops are ids into the reference table`() = runTest {
        val saved = slot<Farm>()
        coEvery { farmRepository.create(capture(saved)) } answers { saved.captured }

        service.saveFarmsForFarmer(farmerId, tenantId, listOf(
            FarmRequest(farmSize = "2 ha", cropIds = listOf(maize))
        ))

        assertThat(saved.captured.cropIds).containsExactly(maize)
    }

    @Test
    fun `an unknown crop id is a 400, not a foreign-key error`() {
        coEvery { farmRepository.existingCropIds(any()) } returns emptySet()

        assertThatThrownBy {
            runBlocking {
                service.saveFarmsForFarmer(farmerId, tenantId, listOf(FarmRequest(cropIds = listOf(maize))))
            }
        }.isInstanceOf(ResponseStatusException::class.java)
            .hasMessageContaining(maize.toString())
    }

    @Test
    fun `an unknown animal type id is a 400, not a foreign-key error`() {
        coEvery { farmRepository.existingAnimalTypeIds(any()) } returns emptySet()

        assertThatThrownBy {
            runBlocking {
                service.saveFarmsForFarmer(farmerId, tenantId, listOf(
                    FarmRequest(productionType = "LIVESTOCK", livestock = herd)
                ))
            }
        }.isInstanceOf(ResponseStatusException::class.java)
            .hasMessageContaining(goatType.toString())
    }

    @Test
    fun `an unknown production type is refused`() {
        assertThatThrownBy {
            runBlocking {
                service.saveFarmsForFarmer(farmerId, tenantId, listOf(FarmRequest(productionType = "ORCHARD")))
            }
        }.isInstanceOf(ResponseStatusException::class.java)
    }

    @Test
    fun `a crop plot carrying a pond is refused`() {
        assertThatThrownBy {
            runBlocking {
                service.saveFarmsForFarmer(farmerId, tenantId, listOf(FarmRequest(fish = pond)))
            }
        }.isInstanceOf(ResponseStatusException::class.java)
            .hasMessageContaining("fish")
    }

    @Test
    fun `a pond with nothing recorded about it is refused`() {
        assertThatThrownBy {
            runBlocking {
                service.saveFarmsForFarmer(farmerId, tenantId, listOf(FarmRequest(productionType = "FISH")))
            }
        }.isInstanceOf(ResponseStatusException::class.java)
            .hasMessageContaining("fish")
    }

    @Test
    fun `one bad plot means none of them are written`() {
        coEvery { farmRepository.create(any()) } answers { firstArg() }

        assertThatThrownBy {
            runBlocking {
                service.saveFarmsForFarmer(farmerId, tenantId, listOf(
                    FarmRequest(farmSize = "2 ha"),
                    FarmRequest(productionType = "FISH")
                ))
            }
        }.isInstanceOf(ResponseStatusException::class.java)

        coVerify(exactly = 0) { farmRepository.create(any()) }
    }
}
