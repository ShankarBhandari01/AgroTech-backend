package com.farmerxential.agri.farms

import com.farmerxential.agri.migration.MigrationTestSupport
import com.farmerxential.agri.modules.users.farmers.data.repository.FarmerR2dbcRepository
import com.farmerxential.agri.modules.users.farms.data.repository.FarmCropR2dbcRepository
import com.farmerxential.agri.modules.users.farms.data.repository.FarmR2dbcRepository
import com.farmerxential.agri.modules.users.farms.data.repository.FarmRepositoryAdapter
import com.farmerxential.agri.modules.users.farms.data.repository.FishUnitR2dbcRepository
import com.farmerxential.agri.modules.users.farms.data.repository.FishUnitSpeciesR2dbcRepository
import com.farmerxential.agri.modules.users.farms.data.repository.LivestockAnimalR2dbcRepository
import com.farmerxential.agri.modules.users.farms.data.repository.LivestockHoldingR2dbcRepository
import com.farmerxential.agri.modules.users.farms.domain.model.Farm
import com.farmerxential.agri.modules.users.farms.domain.model.FeedAffordability
import com.farmerxential.agri.modules.users.farms.domain.model.FishUnit
import com.farmerxential.agri.modules.users.farms.domain.model.LivestockAnimal
import com.farmerxential.agri.modules.users.farms.domain.model.LivestockHolding
import com.farmerxential.agri.modules.users.farms.domain.model.ProductionType
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate
import org.springframework.data.r2dbc.repository.support.R2dbcRepositoryFactory
import java.util.UUID

/**
 * The five child tables, against a real PostgreSQL.
 *
 * Mocked tests cannot see any of what actually breaks here: whether the composite-key inserts bind,
 * whether the `ON CONFLICT (farm_id)` upserts do what a second save needs them to, whether replacing
 * a herd removes the animals it replaced, and whether the hand-written aggregation in
 * FarmerR2dbcRepository names real columns — that last one is a string inside a `@Query`, so a typo
 * compiles and passes every other test in the suite.
 */
class FarmProductionUnitDatabaseTest {

    private val factory by lazy {
        R2dbcRepositoryFactory(R2dbcEntityTemplate(MigrationTestSupport.connectionFactory()))
    }
    private val farms: FarmRepositoryAdapter by lazy {
        FarmRepositoryAdapter(
            factory.getRepository(FarmR2dbcRepository::class.java),
            factory.getRepository(FarmCropR2dbcRepository::class.java),
            factory.getRepository(FishUnitR2dbcRepository::class.java),
            factory.getRepository(FishUnitSpeciesR2dbcRepository::class.java),
            factory.getRepository(LivestockHoldingR2dbcRepository::class.java),
            factory.getRepository(LivestockAnimalR2dbcRepository::class.java)
        )
    }
    private val farmers: FarmerR2dbcRepository by lazy {
        factory.getRepository(FarmerR2dbcRepository::class.java)
    }

    private val tenant = UUID.randomUUID()
    private val farmerId = UUID.randomUUID()
    private val cropId = UUID.randomUUID()

    private val pond = FishUnit(
        cultureSystem = FishUnit.CultureSystem.EARTHEN_POND,
        unitCount = 2,
        species = listOf(FishUnit.Species.CATFISH, FishUnit.Species.TILAPIA),
        stockingQuantity = 4000,
        waterSource = FishUnit.WaterSource.BOREHOLE,
        feedAffordability = FeedAffordability.CANNOT
    )

    /** A shared scratch database: a run must leave it as it found it. */
    @AfterEach
    fun cleanUp() = runBlocking<Unit> {
        val client = MigrationTestSupport.r2dbcClient()
        // farms cascades into every child table, so those need no explicit delete.
        listOf("farms", "farmer_profiles", "users").forEach { table ->
            client.sql("DELETE FROM $table WHERE tenant_id = :tenant")
                .bind("tenant", tenant).fetch().rowsUpdated().block()
        }
        client.sql("DELETE FROM tenants WHERE id = :tenant")
            .bind("tenant", tenant).fetch().rowsUpdated().block()
        client.sql("DELETE FROM crops WHERE id = :crop")
            .bind("crop", cropId).fetch().rowsUpdated().block()
    }

    /** V49 seeds five types; the tests reference them by name rather than hardcoding an id. */
    private fun animalTypeNamed(name: String): UUID =
        MigrationTestSupport.r2dbcClient()
            .sql("SELECT id FROM animal_types WHERE lower(btrim(name)) = lower(:n)")
            .bind("n", name)
            .map { row, _ -> row.get("id", UUID::class.java)!! }
            .one().block()!!

    private fun seedFarmer() {
        val client = MigrationTestSupport.r2dbcClient()
        client.sql(
            """
            INSERT INTO tenants (id, name, slug, code)
            VALUES (:tenant, 'Production Unit Test', :slug, :code)
            """
        ).bind("tenant", tenant)
            .bind("slug", "prod-unit-test-$tenant")
            .bind("code", tenant.toString().take(6).uppercase())
            .fetch().rowsUpdated().block()

        client.sql(
            """
            INSERT INTO users (id, tenant_id, first_name, last_name, phone, password_hash)
            VALUES (:id, :tenant, 'Ebi', 'Preye', '777', 'x')
            """
        ).bind("id", farmerId).bind("tenant", tenant).fetch().rowsUpdated().block()

        client.sql(
            """
            INSERT INTO farmer_profiles (user_id, tenant_id, verification_status)
            VALUES (:id, :tenant, 'PENDING')
            """
        ).bind("id", farmerId).bind("tenant", tenant).fetch().rowsUpdated().block()

        client.sql("INSERT INTO crops (id, name) VALUES (:id, :name)")
            .bind("id", cropId).bind("name", "Maize-$cropId").fetch().rowsUpdated().block()
    }

    private fun unit(
        type: ProductionType,
        cropIds: List<UUID> = emptyList(),
        fish: FishUnit? = null,
        livestock: LivestockHolding? = null
    ) = Farm(
        farmerProfileId = farmerId, tenantId = tenant, productionType = type,
        cropIds = cropIds, fish = fish, livestock = livestock
    )

    @Test
    fun `a pond and its species survive the round trip`() = runBlocking<Unit> {
        seedFarmer()

        farms.create(unit(ProductionType.FISH, fish = pond))
        val stored = farms.findByFarmerProfileId(farmerId).toList().single()

        assertThat(stored.productionType).isEqualTo(ProductionType.FISH)
        assertThat(stored.fish?.cultureSystem).isEqualTo(FishUnit.CultureSystem.EARTHEN_POND)
        assertThat(stored.fish?.feedAffordability).isEqualTo(FeedAffordability.CANNOT)
        assertThat(stored.fish?.species)
            .containsExactlyInAnyOrder(FishUnit.Species.CATFISH, FishUnit.Species.TILAPIA)
    }

    @Test
    fun `a crop plot links to the reference table, not to a string`() = runBlocking<Unit> {
        seedFarmer()

        farms.create(unit(ProductionType.CROP, cropIds = listOf(cropId)))
        val stored = farms.findByFarmerProfileId(farmerId).toList().single()

        assertThat(stored.cropIds).containsExactly(cropId)
    }

    @Test
    fun `replacing a herd removes the animals it replaced`() = runBlocking<Unit> {
        seedFarmer()

        val created = farms.create(unit(ProductionType.LIVESTOCK, livestock = LivestockHolding(
            animals = listOf(
                LivestockAnimal(animalTypeId = animalTypeNamed("Goats"), 12, feedAffordability = FeedAffordability.AFFORD),
                LivestockAnimal(animalTypeId = animalTypeNamed("Pigs"), 4, feedAffordability = FeedAffordability.CANNOT)
            ),
            veterinaryAccess = LivestockHolding.VeterinaryAccess.NONE
        )))

        // The farmer sold the pigs. An edit that merged instead of replacing would keep them.
        farms.update(created.copy(livestock = LivestockHolding(
            animals = listOf(
                LivestockAnimal(animalTypeId = animalTypeNamed("Goats"), 15, feedAffordability = FeedAffordability.AFFORD)
            ),
            veterinaryAccess = LivestockHolding.VeterinaryAccess.VACCINES_ONLY
        )))

        val stored = farms.findByFarmerProfileId(farmerId).toList().single()

        assertThat(stored.livestock?.animals).singleElement().satisfies({
            assertThat(it.animalTypeId).isEqualTo(animalTypeNamed("Goats"))
            assertThat(it.count).isEqualTo(15)
        })
        assertThat(stored.livestock?.veterinaryAccess)
            .isEqualTo(LivestockHolding.VeterinaryAccess.VACCINES_ONLY)
    }

    @Test
    fun `changing a unit's type leaves no herd behind`() = runBlocking<Unit> {
        seedFarmer()

        val created = farms.create(unit(ProductionType.LIVESTOCK, livestock = LivestockHolding(
            animals = listOf(
                LivestockAnimal(animalTypeId = animalTypeNamed("Cattle"), 3, feedAffordability = FeedAffordability.AFFORD)
            )
        )))

        farms.update(created.copy(
            productionType = ProductionType.CROP, livestock = null, cropIds = listOf(cropId)
        ))

        val leftovers = MigrationTestSupport.r2dbcClient()
            .sql("SELECT count(*) AS c FROM livestock_animals WHERE tenant_id = :tenant")
            .bind("tenant", tenant).map { row, _ -> row.get("c", java.lang.Long::class.java)!!.toLong() }
            .one().block()

        assertThat(leftovers).isZero()
    }

    @Test
    fun `existingCropIds tells a real crop from an invented one`() = runBlocking<Unit> {
        seedFarmer()
        val invented = UUID.randomUUID()

        assertThat(farms.existingCropIds(listOf(cropId, invented))).containsExactly(cropId)
    }

    @Test
    fun `the ranked-farmer projection carries every type's capture set`() = runBlocking<Unit> {
        seedFarmer()
        farms.create(unit(ProductionType.FISH, fish = pond))

        val row = farmers.findFilteredRankedFarmersWithUser(
            tenantId = tenant, lga = null, verificationStatus = null,
            minRiskScore = null, createdBy = null, limit = 10, offset = 0
        ).toList().single()

        // The point: the column names in that hand-written aggregation are real.
        assertThat(row.farms).contains("\"productionType\" : \"FISH\"")
        assertThat(row.farms).contains("EARTHEN_POND")
        assertThat(row.farms).contains("CATFISH")
    }
}
