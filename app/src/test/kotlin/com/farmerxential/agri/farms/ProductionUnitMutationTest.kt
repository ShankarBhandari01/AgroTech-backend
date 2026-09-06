package com.farmerxential.agri.farms

import com.farmerxential.agri.modules.media.domain.usecase.MediaService
import com.farmerxential.agri.modules.regions.domain.port.RegionRepositoryPort
import com.farmerxential.agri.modules.users.farms.domain.model.Farm
import com.farmerxential.agri.modules.users.farms.domain.model.FeedAffordability
import com.farmerxential.agri.modules.users.farms.domain.model.FishUnit
import com.farmerxential.agri.modules.users.farms.domain.model.ProductionType
import com.farmerxential.agri.modules.users.farms.domain.port.FarmRepositoryPort
import com.farmerxential.agri.modules.users.farms.domain.usecase.impl.FarmServiceImpl
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.runBlocking
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

/**
 * Editing and deleting one production unit from the admin workspace.
 *
 * The tenant check is the load-bearing part. RLS already makes another tenant's row unreadable, but
 * these methods take an id straight from a URL, so the service has to decide what to say about an id
 * it cannot see — and "404" is the only answer that does not confirm the row exists somewhere.
 */
class ProductionUnitMutationTest {

    private val farmRepository = mockk<FarmRepositoryPort>()
    private val regionRepository = mockk<RegionRepositoryPort>()
    private val mediaService = mockk<MediaService>()
    private val service = FarmServiceImpl(
        farmRepository, regionRepository, mediaService, jacksonObjectMapper()
    )

    private val tenantId = UUID.randomUUID()
    private val otherTenant = UUID.randomUUID()
    private val farmerId = UUID.randomUUID()
    private val unitId = UUID.randomUUID()

    private val pond = Farm(
        id = unitId, farmerProfileId = farmerId, tenantId = tenantId,
        productionType = ProductionType.FISH,
        fish = FishUnit(unitCount = 2, feedAffordability = FeedAffordability.CANNOT)
    )

    @BeforeEach
    fun setUp() {
        coEvery { mediaService.promote(any(), any(), any()) } returns null
        coEvery { regionRepository.findByName(any()) } returns null
        coEvery { farmRepository.existingCropIds(any()) } answers { firstArg<Collection<UUID>>().toSet() }
    }

    @Test
    fun `another tenant's unit is a 404, not a 403`() {
        coEvery { farmRepository.findById(unitId) } returns pond.copy(tenantId = otherTenant)

        assertThatThrownBy { runBlocking { service.getProductionUnit(tenantId, unitId) } }
            .isInstanceOf(ResponseStatusException::class.java)
            .hasMessageContaining("404")
    }

    @Test
    fun `a unit that does not exist is a 404`() {
        coEvery { farmRepository.findById(unitId) } returns null

        assertThatThrownBy { runBlocking { service.deleteProductionUnit(tenantId, unitId) } }
            .isInstanceOf(ResponseStatusException::class.java)
            .hasMessageContaining("404")

        coVerify(exactly = 0) { farmRepository.deleteById(any()) }
    }

    @Test
    fun `deleting a unit removes it, and the children go with it`() = runBlocking<Unit> {
        coEvery { farmRepository.findById(unitId) } returns pond
        coEvery { farmRepository.deleteById(unitId) } returns Unit

        service.deleteProductionUnit(tenantId, unitId)

        // One statement: farms cascades into farm_crops, fish_units, fish_unit_species,
        // livestock_holdings and livestock_animals.
        coVerify(exactly = 1) { farmRepository.deleteById(unitId) }
    }

    @Test
    fun `an edit is validated by the same rules registration uses`() {
        coEvery { farmRepository.findById(unitId) } returns pond

        // A FISH unit that arrives with no `fish` is refused here exactly as it would be at
        // registration — because the edit routes through saveFarmsForFarmer rather than reimplementing it.
        assertThatThrownBy {
            runBlocking {
                service.updateProductionUnit(
                    tenantId, unitId,
                    com.farmerxential.agri.modules.users.farms.dto.request.FarmRequest(productionType = "FISH")
                )
            }
        }.isInstanceOf(ResponseStatusException::class.java)
            .hasMessageContaining("fish")
    }

    @Test
    fun `an edit updates the unit in place rather than adding another`() = runBlocking<Unit> {
        coEvery { farmRepository.findById(unitId) } returns pond
        val saved = slot<Farm>()
        coEvery { farmRepository.update(capture(saved)) } answers { saved.captured }

        service.updateProductionUnit(
            tenantId, unitId,
            com.farmerxential.agri.modules.users.farms.dto.request.FarmRequest(
                productionType = "FISH",
                farmSize = "3 ponds",
                fish = FishUnit(unitCount = 3, feedAffordability = FeedAffordability.STRUGGLING)
            )
        )

        // The id is forced to the unit in the URL, so an admin cannot repoint an edit at another row
        // by putting a different id in the body — and it updates rather than inserting.
        assertThat(saved.captured.id).isEqualTo(unitId)
        assertThat(saved.captured.farmerProfileId).isEqualTo(farmerId)
        assertThat(saved.captured.fish?.unitCount).isEqualTo(3)
        coVerify(exactly = 0) { farmRepository.create(any()) }
    }
}
