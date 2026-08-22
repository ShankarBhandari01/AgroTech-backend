package com.farmerxential.agri.farms

import com.farmerxential.agri.migration.MigrationTestSupport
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
import kotlinx.coroutines.runBlocking
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate
import org.springframework.data.r2dbc.repository.support.R2dbcRepositoryFactory
import java.util.UUID

/**
 * The admin list of every production unit in a tenant.
 *
 * The summary column is a hand-written aggregation over four child tables, so it is exactly the kind
 * of SQL that compiles, passes every mocked test, and renders an empty column in production. And the
 * tenant predicate is worth asserting for the same reason it is worth writing: RLS already scopes
 * this, but the query carries its own filter too, and a filter nobody checks is a filter that can be
 * dropped in a refactor without anything going red.
 */
class ProductionUnitListDatabaseTest {

    private val factory by lazy {
        R2dbcRepositoryFactory(R2dbcEntityTemplate(MigrationTestSupport.connectionFactory()))
    }
    private val farmRepo by lazy { factory.getRepository(FarmR2dbcRepository::class.java) }
    private val farms: FarmRepositoryAdapter by lazy {
        FarmRepositoryAdapter(
            farmRepo,
            factory.getRepository(FarmCropR2dbcRepository::class.java),
            factory.getRepository(FishUnitR2dbcRepository::class.java),
            factory.getRepository(FishUnitSpeciesR2dbcRepository::class.java),
            factory.getRepository(LivestockHoldingR2dbcRepository::class.java),
            factory.getRepository(LivestockAnimalR2dbcRepository::class.java)
        )
    }

    private val tenant = UUID.randomUUID()
    private val otherTenant = UUID.randomUUID()
    private val farmerId = UUID.randomUUID()
    private val otherFarmerId = UUID.randomUUID()
    private val cropId = UUID.randomUUID()

    @AfterEach
    fun cleanUp() = runBlocking<Unit> {
        val client = MigrationTestSupport.r2dbcClient()
        listOf(tenant, otherTenant).forEach { t ->
            listOf("farms", "farmer_profiles", "users").forEach { table ->
                client.sql("DELETE FROM $table WHERE tenant_id = :t").bind("t", t)
                    .fetch().rowsUpdated().block()
            }
            client.sql("DELETE FROM tenants WHERE id = :t").bind("t", t).fetch().rowsUpdated().block()
        }
        client.sql("DELETE FROM crops WHERE id = :c").bind("c", cropId).fetch().rowsUpdated().block()
    }

    /** V49 seeds five types; the tests reference them by name rather than hardcoding an id. */
    private fun animalTypeNamed(name: String): UUID =
        MigrationTestSupport.r2dbcClient()
            .sql("SELECT id FROM animal_types WHERE lower(btrim(name)) = lower(:n)")
            .bind("n", name)
            .map { row, _ -> row.get("id", UUID::class.java)!! }
            .one().block()!!

    private fun seed(tenantId: UUID, userId: UUID, first: String) {
        val client = MigrationTestSupport.r2dbcClient()
        client.sql("INSERT INTO tenants (id, name, slug, code) VALUES (:t, 'PU Test', :s, :c)")
            .bind("t", tenantId).bind("s", "pu-$tenantId")
            .bind("c", tenantId.toString().take(6).uppercase()).fetch().rowsUpdated().block()
        client.sql(
            """
            INSERT INTO users (id, tenant_id, first_name, last_name, phone, password_hash)
            VALUES (:id, :t, :first, 'Preye', '777', 'x')
            """
        ).bind("id", userId).bind("t", tenantId).bind("first", first).fetch().rowsUpdated().block()
        client.sql(
            "INSERT INTO farmer_profiles (user_id, tenant_id, verification_status) VALUES (:id, :t, 'PENDING')"
        ).bind("id", userId).bind("t", tenantId).fetch().rowsUpdated().block()
    }

    private fun seedAll() {
        seed(tenant, farmerId, "Ebi")
        seed(otherTenant, otherFarmerId, "Zara")
        MigrationTestSupport.r2dbcClient()
            .sql("INSERT INTO crops (id, name) VALUES (:id, :n)")
            .bind("id", cropId).bind("n", "Maize-$cropId").fetch().rowsUpdated().block()
    }

    private suspend fun threeUnits() {
        farms.create(Farm(
            farmerProfileId = farmerId, tenantId = tenant, state = "Bayelsa", lga = "Yenagoa",
            productionType = ProductionType.CROP, cropIds = listOf(cropId)
        ))
        farms.create(Farm(
            farmerProfileId = farmerId, tenantId = tenant, state = "Bayelsa",
            productionType = ProductionType.FISH,
            fish = FishUnit(
                unitCount = 2,
                species = listOf(FishUnit.Species.CATFISH),
                feedAffordability = FeedAffordability.CANNOT
            )
        ))
        farms.create(Farm(
            farmerProfileId = farmerId, tenantId = tenant, state = "Rivers",
            productionType = ProductionType.LIVESTOCK,
            livestock = LivestockHolding(animals = listOf(
                LivestockAnimal(animalTypeId = animalTypeNamed("Goats"), 12, feedAffordability = FeedAffordability.AFFORD)
            ))
        ))
    }

    @Test
    fun `every unit in the tenant is listed, with a summary of what it holds`() = runBlocking<Unit> {
        seedAll()
        threeUnits()

        val rows = farms.listProductionUnits(tenant, null, null, null, null, 20, 0)

        assertThat(rows).hasSize(3)
        assertThat(rows.map { it.productionType })
            .containsExactlyInAnyOrder("CROP", "FISH", "LIVESTOCK")
        assertThat(rows).allSatisfy { assertThat(it.farmerName).isEqualTo("Ebi Preye") }

        val summaries = rows.associate { it.productionType to it.summary }
        assertThat(summaries["CROP"]).contains("Maize")
        assertThat(summaries["FISH"]).contains("CATFISH")
        assertThat(summaries["LIVESTOCK"]).contains("12").contains("goats")
    }

    @Test
    fun `filtering by type returns only that type`() = runBlocking<Unit> {
        seedAll()
        threeUnits()

        val rows = farms.listProductionUnits(tenant, "FISH", null, null, null, 20, 0)

        assertThat(rows).singleElement().satisfies({ assertThat(it.productionType).isEqualTo("FISH") })
    }

    @Test
    fun `filters narrow by state and by a search over the farmer and the place`() = runBlocking<Unit> {
        seedAll()
        threeUnits()

        assertThat(farms.listProductionUnits(tenant, null, "Rivers", null, null, 20, 0)).hasSize(1)
        assertThat(farms.listProductionUnits(tenant, null, null, "Yenagoa", null, 20, 0)).hasSize(1)
        assertThat(farms.listProductionUnits(tenant, null, null, null, "ebi", 20, 0)).hasSize(3)
        assertThat(farms.listProductionUnits(tenant, null, null, null, "nobody", 20, 0)).isEmpty()
    }

    @Test
    fun `another tenant's units never appear, and the count agrees with the page`() = runBlocking<Unit> {
        seedAll()
        threeUnits()
        farms.create(Farm(
            farmerProfileId = otherFarmerId, tenantId = otherTenant,
            productionType = ProductionType.CROP
        ))

        assertThat(farms.listProductionUnits(tenant, null, null, null, null, 20, 0)).hasSize(3)
        assertThat(farms.countProductionUnits(tenant, null, null, null, null)).isEqualTo(3)
        assertThat(farms.countProductionUnits(otherTenant, null, null, null, null)).isEqualTo(1)
    }
}
