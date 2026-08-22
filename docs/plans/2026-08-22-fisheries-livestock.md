# Fisheries and Livestock Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Register a fish farmer or a livestock keeper through the same flow that registers a crop farmer, and capture the fields the framework specifies accurately enough for the ML service to score them.

**Architecture:** A pond, a paddock and a maize plot are all rows in `farms`, told apart by a new `production_type` column, with the type-specific capture set in a child table keyed to `farms.id` — `farm_crops` (joining the existing `crops` reference table), `fish_units` + `fish_unit_species`, `livestock_holdings` + `livestock_animals`. The framework's vocabularies are `CHECK` constraints as well as Kotlin enums, so they hold for every writer. The backend derives nothing — `farmers_ml_profiles` is being retired, so the ML service computes TLU, feed affordability and vet access from those tables at scoring time. No new endpoints, no second scorer, no derived columns.

> **Tasks 1–5 below are the historical record of execution, and their storage decisions were reversed by Task 6.** The code blocks in them show `details jsonb`, which no longer exists. Read Task 6 and `docs/plans/2026-08-22-production-units-storage-analysis.md` for what shipped.

**Tech Stack:** Kotlin 2.0, Spring WebFlux + coroutines, R2DBC/Postgres, Flyway, Jackson, JUnit 5 + MockK, AssertJ.

**Spec:** `docs/plans/2026-08-22-fisheries-livestock-design.md`
**Source requirement:** `docs/requirements/FarmerXential_Fisheries_Livestock_Framework.pdf`

## Global Constraints

- **This is not scheduled work.** §6 of the framework: crops and the register-to-score loop stay the priority; fisheries and livestock are "planned, designed extensions — not yet built". Do not start this plan without the go-ahead.
- **Do not commit.** Every task ends at a green test run. The user stages and commits their own history. (This replaces the "Commit" step the writing-plans skill's template normally ends each task with.)
- **Derive nothing, store nothing computed.** `farmers_ml_profiles` is being retired. If a task starts to look like it needs a feature column, it is the wrong task — the ML service derives from the production-unit tables. The reference for what it derives is in the design doc's *How it reaches the score*; keep that table current, because it is the only written record of the TLU factors and the worst-answer rule.
- **Do not touch `FarmersMlProfileEntity` / `FarmersMlProfileR2dbcRepository`.** They are dead code (`docs/ARCHITECTURE.md:83`) and they go with the table's retirement, which is separate work. Deleting them here entangles two changes for no gain.
- **Module location:** everything lives under `app/src/main/kotlin/com/farmerxential/agri/modules/users/farms/`. It is a sub-package of the `users` component, so no new feature edge appears in `ArchitectureRulesTest`'s baseline.
- **One TOP-LEVEL type per file, named after it.** Rule 6. Nested types are invisible to it (the regex is anchored at column 0), which is why the whole `details` vocabulary is one file. Do not split it into sixteen.
- **`domain/` must not import `data/`.** Rule 3, baseline empty.
- **JSONB convention:** domain models carry raw JSON `String`; only the adapter wraps in `io.r2dbc.postgresql.codec.Json`. Follow `FarmRepositoryAdapter.toEntity`/`toDomain` exactly.
- **Enum values are the wire contract.** `AFFORD` / `STRUGGLING` / `CANNOT`, `EARTHEN_POND` / `CONCRETE_TANK` / `TARPAULIN_TANK` / `CAGE_OR_PEN`, `FINGERLING` / `JUVENILE` / `GROW_OUT` / `READY_FOR_HARVEST`, `POULTRY` / `GOATS` / `PIGS` / `CATTLE` / `RABBITS`. Copied from the framework §3.2, §3.4, §4.1, §4.3 — do not invent synonyms.
- **Build command:** `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain` — this repo has no `gradlew`.
- **Migration tests need PostgreSQL 17.** The local compose Postgres is `postgis:16-3.4-alpine` and the baseline fixture was dumped from prod's PG17, so it fails on `SET transaction_timeout`. Run a throwaway 17 and point the override at it:

  ```bash
  docker run -d --name agri-pg17-test -e POSTGRES_PASSWORD=postgrespassword -p 5433:5432 postgres:17-alpine
  export MIGRATION_TEST_JDBC_URL=jdbc:postgresql://localhost:5433/postgres
  ```

  Without it the migration test **skips** rather than fails, and Task 1 can look green while asserting nothing.

---

### Task 1: Migration and schema test

**Files:**
- Create: `app/src/main/resources/db/migration/V47__production_types.sql`
- Test: `app/src/test/kotlin/com/farmerxential/agri/migration/ProductionTypeSchemaTest.kt`

**Interfaces:**
- Consumes: nothing.
- Produces: `farms.production_type VARCHAR(20) NOT NULL DEFAULT 'CROP'`, `farms.details JSONB NULL`.

- [x] **Step 1: Write the failing test**

Create `app/src/test/kotlin/com/farmerxential/agri/migration/ProductionTypeSchemaTest.kt`:

```kotlin
package com.farmerxential.agri.migration

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * The default on production_type is the whole backfill: every farms row that existed before this
 * migration is a crop plot, and a default is what makes that true for inserts written against the
 * old shape as well as for rows already stored. Asserted rather than assumed, because "every
 * existing farmer silently became type-less" is not a failure anything else here would notice.
 */
class ProductionTypeSchemaTest {

    @Test
    fun `every pre-existing farm is a crop plot`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val row = connection.createStatement().executeQuery(
                """
                SELECT column_default, is_nullable FROM information_schema.columns
                 WHERE table_name = 'farms' AND column_name = 'production_type'
                """
            ).use { it.next(); it.getString(1) to it.getString(2) }

            assertThat(row.first).contains("CROP")
            assertThat(row.second).isEqualTo("NO")
        }
    }

    @Test
    fun `details is nullable jsonb`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val row = connection.createStatement().executeQuery(
                """
                SELECT data_type, is_nullable FROM information_schema.columns
                 WHERE table_name = 'farms' AND column_name = 'details'
                """
            ).use { it.next(); it.getString(1) to it.getString(2) }

            assertThat(row).isEqualTo("jsonb" to "YES")
        }
    }
}
```

- [x] **Step 2: Run it and watch it fail**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*ProductionTypeSchemaTest*'`

Expected: FAIL — the columns do not exist. If it **skips**, the PG17 override from Global Constraints is not set; fix that before going on, because a skipping test cannot fail.

- [x] **Step 3: Write the migration**

Create `app/src/main/resources/db/migration/V47__production_types.sql`:

```sql
-- Fisheries and livestock, per docs/plans/2026-08-22-fisheries-livestock-design.md.
--
-- `farms` now holds ponds, tanks, cages and paddocks as well as crop plots. The table keeps its
-- name: renaming it and its Kotlin surface is a large mechanical diff across modules for a word.
-- Read `farms` as "production units".
--
-- Two columns and an index is the whole schema change. There is deliberately no derived feature
-- column here — farmers_ml_profiles is being retired, and the ML service computes TLU, feed
-- affordability and veterinary access from `details` at scoring time.

ALTER TABLE farms
    ADD COLUMN production_type VARCHAR(20) NOT NULL DEFAULT 'CROP',
    ADD COLUMN details         JSONB;

-- The lookup every type-aware read makes: this farmer's units, of this type.
CREATE INDEX farms_production_type ON farms (farmer_profile_id, production_type);
```

No RLS statement: `farms` is already covered by V34's policy and new columns inherit it. That is most
of the argument for reusing the table.

- [x] **Step 4: Run the test and watch it pass**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*ProductionTypeSchemaTest*'`
Expected: PASS, 2 tests.

---

### Task 2: The capture vocabulary

**Files:**
- Create: `app/src/main/kotlin/com/farmerxential/agri/modules/users/farms/domain/model/ProductionType.kt`
- Create: `app/src/main/kotlin/com/farmerxential/agri/modules/users/farms/domain/model/ProductionDetails.kt`
- Test: `app/src/test/kotlin/com/farmerxential/agri/farms/ProductionDetailsTest.kt`

**Interfaces:**
- Consumes: nothing.
- Produces:
  - `enum class ProductionType { CROP, FISH, LIVESTOCK }`
  - `sealed interface ProductionDetails`, with `ProductionDetails.Fish`, `ProductionDetails.Livestock`, `ProductionDetails.Animal`, `ProductionDetails.RecentLosses` and the enums nested inside it
  - `ProductionDetails.parse(type: ProductionType, raw: Map<String, Any?>?, mapper: ObjectMapper): ProductionDetails?` — throws `ResponseStatusException(BAD_REQUEST)` on an unknown value

- [x] **Step 1: Write the failing test**

Create `app/src/test/kotlin/com/farmerxential/agri/farms/ProductionDetailsTest.kt`:

```kotlin
package com.farmerxential.agri.farms

import com.farmerxential.agri.modules.users.farms.domain.model.ProductionDetails
import com.farmerxential.agri.modules.users.farms.domain.model.ProductionType
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.web.server.ResponseStatusException

/**
 * The enums ARE the validator. This asserts that a typo is refused at the boundary rather than
 * stored and discovered months later as a category the model has never been trained on — which
 * matters more here than usual, because nothing in the backend ever reads these values back.
 */
class ProductionDetailsTest {

    private val mapper = jacksonObjectMapper()

    @Test
    fun `a fish pond parses into typed values`() {
        val parsed = ProductionDetails.parse(
            ProductionType.FISH,
            mapOf(
                "cultureSystem" to "EARTHEN_POND",
                "unitCount" to 3,
                "species" to listOf("CATFISH", "TILAPIA"),
                "stockingQuantity" to 4000,
                "productionStage" to "GROW_OUT",
                "waterSource" to "BOREHOLE",
                "feedType" to "COMMERCIAL_FLOATING",
                "feedAffordability" to "STRUGGLING"
            ),
            mapper
        ) as ProductionDetails.Fish

        assertThat(parsed.cultureSystem).isEqualTo(ProductionDetails.CultureSystem.EARTHEN_POND)
        assertThat(parsed.unitCount).isEqualTo(3)
        assertThat(parsed.species).containsExactly(
            ProductionDetails.Species.CATFISH, ProductionDetails.Species.TILAPIA
        )
        assertThat(parsed.feedAffordability).isEqualTo(ProductionDetails.FeedAffordability.STRUGGLING)
    }

    @Test
    fun `a livestock keeper's animals parse one entry per type`() {
        val parsed = ProductionDetails.parse(
            ProductionType.LIVESTOCK,
            mapOf(
                "animals" to listOf(
                    mapOf("type" to "GOATS", "count" to 12, "purpose" to "MEAT",
                          "feedType" to "grazing", "feedAffordability" to "CANNOT"),
                    mapOf("type" to "POULTRY", "count" to 40, "purpose" to "EGGS",
                          "feedType" to "layer mash", "feedAffordability" to "AFFORD")
                ),
                "housingSystem" to "SEMI_INTENSIVE",
                "waterAccess" to "UNRELIABLE",
                "veterinaryAccess" to "NONE",
                "recentLosses" to mapOf("count" to 5, "cause" to "DISEASE")
            ),
            mapper
        ) as ProductionDetails.Livestock

        assertThat(parsed.animals).hasSize(2)
        assertThat(parsed.animals[0].type).isEqualTo(ProductionDetails.AnimalType.GOATS)
        assertThat(parsed.veterinaryAccess).isEqualTo(ProductionDetails.VeterinaryAccess.NONE)
        assertThat(parsed.recentLosses?.count).isEqualTo(5)
    }

    @Test
    fun `an unknown enum value is a 400, not a stored surprise`() {
        assertThatThrownBy {
            ProductionDetails.parse(
                ProductionType.FISH,
                mapOf("cultureSystem" to "SWIMMING_POOL", "feedAffordability" to "AFFORD"),
                mapper
            )
        }.isInstanceOf(ResponseStatusException::class.java)
            .hasMessageContaining("cultureSystem")
    }

    @Test
    fun `a crop plot has no details, and sending some is refused`() {
        assertThat(ProductionDetails.parse(ProductionType.CROP, null, mapper)).isNull()

        assertThatThrownBy {
            ProductionDetails.parse(ProductionType.CROP, mapOf("unitCount" to 2), mapper)
        }.isInstanceOf(ResponseStatusException::class.java)
    }

    @Test
    fun `a fish unit must say something about feed`() {
        assertThatThrownBy {
            ProductionDetails.parse(ProductionType.FISH, mapOf("unitCount" to 2), mapper)
        }.isInstanceOf(ResponseStatusException::class.java)
            .hasMessageContaining("feedAffordability")
    }

    @Test
    fun `re-serializing a parsed value normalizes it`() {
        val parsed = ProductionDetails.parse(
            ProductionType.LIVESTOCK,
            mapOf(
                "animals" to listOf(mapOf("type" to "PIGS", "count" to 6, "feedAffordability" to "AFFORD")),
                "unexpectedKey" to "ignored by the shared lenient mapper"
            ),
            mapper
        )

        // What lands in the column is the shape the enums define, not what the client happened to
        // send — a reader never has to cope with two spellings of the same answer.
        assertThat(mapper.writeValueAsString(parsed)).doesNotContain("unexpectedKey")
    }
}
```

- [x] **Step 2: Run it and watch it fail**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*ProductionDetailsTest*'`
Expected: FAIL — unresolved reference `ProductionType`.

- [x] **Step 3: Write `ProductionType.kt`**

```kotlin
package com.farmerxential.agri.modules.users.farms.domain.model

/**
 * What a row in `farms` actually is. The table kept its name when it stopped being only about land;
 * this column is what tells a catfish pond from a maize plot.
 *
 * A farmer's farming type is DERIVED from the distinct values across their units — "mixed" is what
 * more than one of these means, and is deliberately not a fourth constant. A stored copy on
 * farmer_profiles would go stale the moment somebody adds a pond.
 */
enum class ProductionType { CROP, FISH, LIVESTOCK }
```

- [x] **Step 4: Write `ProductionDetails.kt`**

```kotlin
package com.farmerxential.agri.modules.users.farms.domain.model

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.convertValue
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException

/**
 * The type-specific capture set for one production unit, from the Fisheries & Livestock Framework
 * §3.2 (fish) and §4.1 (livestock).
 *
 * Everything nests inside this one interface on purpose. ArchitectureRulesTest rule 6 counts
 * TOP-LEVEL declarations, so this is one compliant file instead of sixteen near-empty ones, and the
 * vocabulary for a thing stays where the thing is — the shape PredictionQueueConsumer already uses.
 *
 * The enums are the validator. Jackson throws on a value it cannot map, [parse] turns that into a
 * 400, and a typo therefore never reaches the column. That is the only guard these values get: the
 * backend never reads them back, so nothing downstream would ever notice a bad one.
 */
sealed interface ProductionDetails {

    /** §3.2. The site's own GPS lives on the farm row, not here. */
    data class Fish(
        val cultureSystem: CultureSystem? = null,
        val unitCount: Int? = null,
        val unitSize: String? = null,
        val species: List<Species> = emptyList(),
        val speciesOther: String? = null,
        val stockingQuantity: Int? = null,
        val productionStage: ProductionStage? = null,
        val waterSource: WaterSource? = null,
        val feedType: FishFeedType? = null,
        val feedAffordability: FeedAffordability
    ) : ProductionDetails

    /** §4.1. [animals] is one entry per type kept, because count and feed are per type (§4.3). */
    data class Livestock(
        val animals: List<Animal> = emptyList(),
        val housingSystem: HousingSystem? = null,
        val waterAccess: WaterAccess? = null,
        val veterinaryAccess: VeterinaryAccess? = null,
        val recentLosses: RecentLosses? = null
    ) : ProductionDetails

    data class Animal(
        val type: AnimalType,
        val count: Int = 0,
        val purpose: Purpose? = null,
        /** Free text against the per-animal list in §4.3 — the phrasing varies by area and species. */
        val feedType: String? = null,
        val feedAffordability: FeedAffordability
    )

    data class RecentLosses(val count: Int = 0, val cause: LossCause = LossCause.UNKNOWN)

    enum class CultureSystem { EARTHEN_POND, CONCRETE_TANK, TARPAULIN_TANK, CAGE_OR_PEN }
    enum class Species { CATFISH, TILAPIA, HETEROCLARIAS, OTHER }
    enum class ProductionStage { FINGERLING, JUVENILE, GROW_OUT, READY_FOR_HARVEST }
    enum class WaterSource { BOREHOLE, WELL, RIVER_CREEK, RAIN_FED, OTHER }
    enum class FishFeedType { COMMERCIAL_FLOATING, COMMERCIAL_SINKING, LOCALLY_FORMULATED, FARM_MADE }
    enum class AnimalType { POULTRY, GOATS, PIGS, CATTLE, RABBITS }
    enum class Purpose { MEAT, EGGS, BREEDING, DAIRY, MIXED }
    enum class HousingSystem { FREE_RANGE, SEMI_INTENSIVE, INTENSIVE }
    enum class WaterAccess { RELIABLE, UNRELIABLE }
    enum class VeterinaryAccess { VET_AND_VACCINES, VACCINES_ONLY, NONE }
    enum class LossCause { DISEASE, FLOOD, THEFT, UNKNOWN }

    /**
     * §3.4 and §4.3: feed is a first-class vulnerability signal, so the answer is mandatory on every
     * fish and livestock unit rather than an optional extra.
     *
     * Declared worst-last on purpose. The ML service takes the worst answer a farmer gave across all
     * their enterprises, and this ordering is what lets that be a max rather than a lookup table.
     */
    enum class FeedAffordability { AFFORD, STRUGGLING, CANNOT }

    companion object {
        /**
         * Turn the client's untyped map into a validated value, or refuse it.
         *
         * A CROP unit has no details and is not allowed to carry any: accepting them would create a
         * second, unvalidated place to put capture data, which is how a field ends up written by the
         * app and read by nobody.
         */
        fun parse(
            type: ProductionType,
            raw: Map<String, Any?>?,
            mapper: ObjectMapper
        ): ProductionDetails? {
            if (type == ProductionType.CROP) {
                if (!raw.isNullOrEmpty()) {
                    throw ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "A CROP unit carries its crops in `crops`, not in `details`"
                    )
                }
                return null
            }
            val body = raw ?: throw ResponseStatusException(
                HttpStatus.BAD_REQUEST, "A $type unit needs `details`"
            )
            return try {
                when (type) {
                    ProductionType.FISH -> mapper.convertValue<Fish>(body)
                    ProductionType.LIVESTOCK -> mapper.convertValue<Livestock>(body)
                    ProductionType.CROP -> null
                }
            } catch (e: IllegalArgumentException) {
                // Jackson wraps the offending field path in the message, which is the most useful
                // thing we can tell the caller — keep it rather than replacing it with "invalid".
                throw ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid `details` for a $type unit: ${e.cause?.message ?: e.message}",
                    e
                )
            }
        }
    }
}
```

- [x] **Step 5: Run the test and watch it pass**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*ProductionDetailsTest*'`
Expected: PASS, 6 tests. `feedAffordability` being non-null in `Fish` and `Animal` is what makes the "must say something about feed" test pass — Jackson's Kotlin module refuses a missing non-nullable constructor parameter.

---

### Task 3: Carry `productionType` and `details` end to end

**Files:**
- Modify: `.../users/farms/domain/model/Farm.kt`
- Modify: `.../users/farms/data/entity/FarmEntity.kt`
- Modify: `.../users/farms/data/repository/FarmRepositoryAdapter.kt`
- Modify: `.../users/farms/dto/request/FarmRequest.kt`
- Modify: `.../users/farms/dto/response/FarmResponse.kt`
- Modify: `.../users/farms/domain/usecase/impl/FarmServiceImpl.kt:74-99`
- Modify: `.../users/farmers/data/repository/FarmerR2dbcRepository.kt:73-89`
- Test: `app/src/test/kotlin/com/farmerxential/agri/farms/FarmServiceProductionTypeTest.kt`

**Interfaces:**
- Consumes: `ProductionType`, `ProductionDetails.parse` (Task 2).
- Produces: `Farm.productionType: ProductionType`, `Farm.details: String?` (raw JSON); `FarmRequest.productionType: String?`, `FarmRequest.details: Map<String, Any?>?`; the same two fields on `FarmResponse` and in the `farms` json_build_object projection. `FarmServiceImpl`'s constructor is unchanged — four arguments.

- [x] **Step 1: Write the failing test**

Create `app/src/test/kotlin/com/farmerxential/agri/farms/FarmServiceProductionTypeTest.kt`:

```kotlin
package com.farmerxential.agri.farms

import com.farmerxential.agri.modules.media.domain.usecase.MediaService
import com.farmerxential.agri.modules.regions.domain.port.RegionRepositoryPort
import com.farmerxential.agri.modules.users.farms.domain.model.Farm
import com.farmerxential.agri.modules.users.farms.domain.model.ProductionType
import com.farmerxential.agri.modules.users.farms.domain.port.FarmRepositoryPort
import com.farmerxential.agri.modules.users.farms.domain.usecase.impl.FarmServiceImpl
import com.farmerxential.agri.modules.users.farms.dto.request.FarmRequest
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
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

    @BeforeEach
    fun setUp() {
        coEvery { mediaService.promote(any()) } returns null
        coEvery { regionRepository.findByName(any()) } returns null
    }

    @Test
    fun `a pond is stored as a FISH unit with its details as JSON`() = runTest {
        val saved = slot<Farm>()
        coEvery { farmRepository.create(capture(saved)) } answers { saved.captured }

        service.saveFarmsForFarmer(farmerId, tenantId, listOf(
            FarmRequest(
                productionType = "FISH",
                location = "Creek road",
                details = mapOf(
                    "cultureSystem" to "EARTHEN_POND",
                    "unitCount" to 2,
                    "feedAffordability" to "CANNOT"
                )
            )
        ))

        assertThat(saved.captured.productionType).isEqualTo(ProductionType.FISH)
        assertThat(saved.captured.details).contains("EARTHEN_POND")
    }

    @Test
    fun `a request that omits the type is still a crop plot`() = runTest {
        val saved = slot<Farm>()
        coEvery { farmRepository.create(capture(saved)) } answers { saved.captured }

        service.saveFarmsForFarmer(farmerId, tenantId, listOf(FarmRequest(farmSize = "2 ha")))

        assertThat(saved.captured.productionType).isEqualTo(ProductionType.CROP)
        assertThat(saved.captured.details).isNull()
    }

    @Test
    fun `an unknown production type is refused`() = runTest {
        assertThatThrownBy {
            kotlinx.coroutines.runBlocking {
                service.saveFarmsForFarmer(farmerId, tenantId, listOf(FarmRequest(productionType = "ORCHARD")))
            }
        }.isInstanceOf(ResponseStatusException::class.java)
    }

    @Test
    fun `one bad plot means none of them are written`() = runTest {
        coEvery { farmRepository.create(any()) } answers { firstArg() }

        assertThatThrownBy {
            kotlinx.coroutines.runBlocking {
                service.saveFarmsForFarmer(farmerId, tenantId, listOf(
                    FarmRequest(farmSize = "2 ha"),
                    FarmRequest(productionType = "FISH", details = mapOf("cultureSystem" to "SWIMMING_POOL"))
                ))
            }
        }.isInstanceOf(ResponseStatusException::class.java)

        // The transaction would roll back anyway, but validating everything up front means the
        // failure never depends on that — and the error names the bad plot, not the third insert.
        coVerify(exactly = 0) { farmRepository.create(any()) }
    }
}
```

- [x] **Step 2: Run it and watch it fail**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*FarmServiceProductionTypeTest*'`
Expected: FAIL — `FarmRequest` has no `productionType`.

- [x] **Step 3: Add the two fields to the model, entity, adapter and DTOs**

`Farm.kt` — add after `farmCoordinates`:

```kotlin
    /**
     * What this unit is. Defaulted rather than nullable: every row that existed before V47 is a crop
     * plot, and the column says so too.
     */
    val productionType: ProductionType = ProductionType.CROP,
    /** Type-specific capture set as raw JSON text, parsed via ProductionDetails. Null for CROP. */
    val details: String? = null,
```

`FarmEntity.kt` — add before `createdAt`:

```kotlin
    @Column("production_type")
    val productionType: String = ProductionType.CROP.name,

    @Column("details")
    val details: Json? = null,
```

`FarmRepositoryAdapter.kt` — extend both mappers:

```kotlin
    private fun FarmEntity.toDomain() = Farm(
        // ...unchanged fields...
        productionType = ProductionType.valueOf(productionType),
        details = details?.asString(),
        createdAt = createdAt, updatedAt = updatedAt
    )

    private fun Farm.toEntity() = FarmEntity(
        // ...unchanged fields...
        productionType = productionType.name,
        details = details?.let { Json.of(it) },
        createdAt = createdAt, updatedAt = updatedAt
    )
```

`FarmRequest.kt` — add:

```kotlin
    /** `CROP` (the default when absent, so every existing client payload stays valid), `FISH` or `LIVESTOCK`. */
    val productionType: String? = null,
    /** Type-specific capture set — see ProductionDetails. Must be absent for a CROP unit. */
    val details: Map<String, Any?>? = null,
```

`FarmResponse.kt` — add `val productionType: String`, `val details: String?` and the two lines in `from`:

```kotlin
            productionType = farm.productionType.name,
            details = farm.details,
```

- [x] **Step 4: Parse and validate in `FarmServiceImpl`**

Replace the body of `saveFarmsForFarmer` so every plot is validated before any is written:

```kotlin
    @Transactional
    override suspend fun saveFarmsForFarmer(
        farmerProfileId: UUID,
        tenantId: UUID,
        farms: List<FarmRequest>
    ): List<Farm> {
        // Validate the whole batch first. A bad third plot must not leave the first two persisted —
        // the transaction would undo them, but a caller reading the error should learn which plot
        // was wrong, not which insert happened to run last.
        val parsed = farms.map { req ->
            val productionType = req.productionType?.let {
                runCatching { ProductionType.valueOf(it.uppercase()) }.getOrElse {
                    throw ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Unknown production type '${req.productionType}'. Expected CROP, FISH or LIVESTOCK"
                    )
                }
            } ?: ProductionType.CROP
            Triple(req, productionType, ProductionDetails.parse(productionType, req.details, objectMapper))
        }

        return parsed.map { (req, productionType, details) ->
            val existingId = req.id?.let { runCatching { UUID.fromString(it) }.getOrNull() }
            val (photoLat, photoLng, photoVerified) = resolvePhotoVerification(req)
            val farm = Farm(
                // ...existing fields unchanged...
                productionType = productionType,
                // Store the re-serialized parsed value, not req.details: what lands in the column is
                // the normalized shape the enums define, so the ML service never meets two spellings
                // of the same answer.
                details = details?.let { objectMapper.writeValueAsString(it) },
                updatedAt = LocalDateTime.now()
            )
            if (existingId != null) farmRepository.update(farm) else farmRepository.create(farm)
        }
    }
```

- [x] **Step 5: Add the fields to the farmer projection**

`FarmerR2dbcRepository.kt`, inside the `json_build_object` at lines 73-89, after `'farmPhoto', f.farm_photo,`:

```sql
                    'productionType', f.production_type,
                    'details', f.details::text,
```

The `::text` cast matches how `crops` and `farm_coordinates` are handled — `FarmResponse.details` is a `String?`, and the aggregation must deserialize straight into `List<FarmResponse>`.

- [x] **Step 6: Run the test and watch it pass**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*FarmServiceProductionTypeTest*'`
Expected: PASS, 4 tests.

- [x] **Step 7: Run the whole suite**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test`
Expected: PASS. Watch two in particular:
- `ArchitectureRulesTest` — rules 3 and 6. A failure means a type was split into the wrong file or a layer was crossed.
- `RegisterUserUseCaseTest` — it stubs `farmService.saveFarmsForFarmer`, so it should be unaffected; if it moved, the signature changed and it should not have.

---

### Task 4: A fish farmer registers, end to end

**Files:**
- Test: `app/src/test/kotlin/com/farmerxential/agri/users/RegisterFishFarmerTest.kt`
- Modify: `docs/API_REFERENCE.md`
- Modify: `docs/plans/2026-08-22-fisheries-livestock-design.md` (status line only)

**Interfaces:**
- Consumes: everything above. Produces nothing — this is the task that proves the framework's central claim, that a fish farmer travels the same pipeline as a crop farmer.

- [x] **Step 1: Write the test**

Model it on the existing `RegisterUserUseCaseTest` setup (same mocks, same construction) and add:

```kotlin
    @Test
    fun `a farmer whose only unit is a pond still reaches the scorer`() = runTest {
        // ...the standard RegisterUserUseCaseTest arrangement, with the farmer profile carrying:
        //     farms = listOf(FarmRequest(
        //         productionType = "FISH",
        //         details = mapOf("unitCount" to 2, "feedAffordability" to "STRUGGLING")))

        useCase.execute(tenantId, request)

        // Same staging gate as a crop farmer.
        coVerify { farmerRepository.create(match { it.verificationStatus == "PENDING" }) }
        // Same scorer. This is the line that makes "one system, multiple farming types" true rather
        // than aspirational: no fish-specific queue, no fish-specific task type.
        coVerify { predictionQueue.enqueueFarmerPrediction(tenantId.toString(), any()) }
    }
```

- [x] **Step 2: Run it**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*RegisterFishFarmerTest*'`
Expected: PASS with no production change. If it fails, something in Task 3 put a type-specific branch in the shared path, which is the one thing §5 forbids.

- [x] **Step 3: Update the API reference**

`docs/API_REFERENCE.md`: add `productionType` and `details` to the `farms[]` element of the create/update farmer payload, with the enum values from Task 2 and a note that omitting `productionType` means `CROP`.

- [x] **Step 4: Hand the derivation spec to the ML service**

The backend now captures everything and derives nothing, so no score moves until the ML service reads `details`. Send the owner the design doc's *How it reaches the score* table — the TLU factors, the worst-answer rule for feed affordability, and the `details` key/value tables for both types. Flip the design doc's status line from `design, awaiting review` to `built; scoring pending ML service` so the next reader knows which half is live.

---

## Task 5 (added after execution): fold `crops` into `details`

Requested once Tasks 1–4 were green, and it is the change that makes this design's central claim
true rather than two-thirds true. V47 gave ponds and paddocks a `details` column and left crop plots
reading from a `crops` column of their own, so anyone reading a production unit had to know which of
two places *this* row kept its answers in.

Counted before touching anything: the `farms.crops` field had **8 Kotlin call sites, 0 test
references and 0 Postman references** — `Farm`, `FarmEntity`, both adapter mappers, `FarmRequest`,
`FarmResponse` (field + `from`), `FarmServiceImpl`, and the `json_build_object` projection. Small,
contained, and completely untested, which is its own warning.

- [x] `ProductionDetails.Crop(crops: List<String>)`, and `parse` reads CROP from `details` instead of
  refusing it. CROP is the one type whose `details` may be absent — crops were optional before they
  moved, whereas a pond with no feed answer cannot be scored.
- [x] `crops` removed from all 8 sites.
- [x] `V48__crops_into_details.sql` — `UPDATE … SET details = jsonb_build_object('crops', crops)`,
  then `DROP COLUMN crops`. Guarded on `details IS NULL`: nothing could have written `details` on a
  CROP row, but overwriting a pond's feed answers with a crop list would be unrecoverable.
- [x] Tests: the old "a CROP unit must not carry details" inverted into three — crops parse from
  `details`, a crop plot may record nothing yet while a pond may not, and a crop plot carrying
  `unitCount` is refused. Plus a DB round-trip test and a schema test that the column is gone.
- [x] `docs/API_REFERENCE.md` carries a **breaking change** notice.

**`farmer_profiles.crops` was left alone.** Dead since V15 moved that data into `farms`, and no
Kotlin or SQL reads it — but its removal belongs with the rest of the pre-split `farmer_profiles`
columns, not smuggled into a fisheries migration.

**Not done: the frontend.** `agri-ews` sends and reads `farms[].crops` and must ship the matching
change; in-flight registration drafts (30-day lifetime) hold form snapshots with the old key, so a
resumed draft shows an empty crops box. A deprecation alias was considered and rejected — an alias
means two names for one thing, which is the state being left.

## Task 6 (added after execution): child tables instead of `details`

Requested after Task 5, and it reverses this plan's storage decision. The analysis is in
`docs/plans/2026-08-22-production-units-storage-analysis.md`; the summary is that the argument
against tables in the design doc was overstated (child tables re-declare nothing, and the read is a
LEFT JOIN not a union), and that `crops` was already a reference table `crop_health` keys on — so
free-text crop names could never be joined to crop-health data.

- [x] `V47__production_types.sql` and `V48__crops_into_details.sql` **deleted and replaced** by a
  single `V47__production_units.sql`. Neither had been committed or deployed, so shipping "add a
  column" followed by "drop the column we added" as permanent history would have recorded a decision
  reversed before anyone depended on it.
- [x] Five tables: `farm_crops`, `fish_units`, `fish_unit_species`, `livestock_holdings`,
  `livestock_animals`. Each with `tenant_id`, the V36 policy pair, explicit grants, and `CHECK`
  constraints carrying the framework's vocabularies.
- [x] The crop backfill matches each stored name to `crops` case-insensitively and trimmed, adds the
  ones it has not seen, and `RAISE NOTICE`s every count (the V38 pattern). Field-collected data is
  not guessable, so nothing is dropped in silence.
- [x] `ProductionDetails` split into `FishUnit`, `LivestockHolding`, `LivestockAnimal` and a shared
  `FeedAffordability`; five entities and five R2DBC repositories; `FarmRepositoryPort` extended so
  `Farm` is the aggregate — create/update write the children, reads load them.
- [x] Tests: the parse-layer tests are gone (there is no parse layer), replaced by service tests for
  the type/payload pairing and crop-id validation, and `FarmProductionUnitDatabaseTest` for the five
  tables — round trip, replace-wise child writes, type change leaving no herd behind, and the
  projection SQL.

**The API now takes crop ids, not names.** The migration inserts unmatched names because that is
one-off recovery of existing field data; accepting free text at runtime would let "Maiz" become a
permanent reference row. An unknown id is a 400 naming the id.

**The frontend cost went up.** `agri-ews` must send `cropIds` from `GET /admin-dashboard/crops` and
typed `fish`/`livestock` objects. In-flight drafts still hold the oldest shape.

## Deviations during execution

**`parse` reads strictly, and an unknown KEY is now a 400 too.** The plan assumed the injected
`ObjectMapper` would be used as-is and listed lenient key handling as an accepted gap. It is not
acceptable here: Spring Boot's shared mapper disables `FAIL_ON_UNKNOWN_PROPERTIES`, and since nothing
in the backend ever reads `details` back, a misspelled key — `feedAffordabilty` — would be dropped in
silence and surface as missing training data months later. `parse` now reads through
`mapper.reader(FAIL_ON_UNKNOWN_PROPERTIES).forType(...)`, which turns the feature back on for this
one read without copying the mapper or changing global config. Covered by *a misspelled key is
refused rather than silently dropped*.

That test also had to be written more carefully than the plan's version: a payload missing a required
field fails for THAT reason first, so the unknown-key case needs an otherwise-complete payload or it
proves nothing. The first draft asserted on the typo's name and got the missing-field message.

**Test-run environment.** `docker` was unavailable, so the migration tests ran against a throwaway
PostgreSQL 17 cluster from Homebrew on port 5433 rather than the container in Global Constraints. Two
missing symlinks in that Homebrew install had to be created first (`/opt/homebrew/share/postgresql@17`
and `/opt/homebrew/lib/postgresql@17`) — the same breakage that leaves `brew services postgresql@17`
in an `error` state. The build also needs `JAVA_HOME` on JDK 21: the default JDK here is 25, which
Gradle 8.8 rejects outright.

**One test file added beyond the plan.** `FarmProductionTypeDatabaseTest` — see the self-review note
below for why the plan's coverage was not enough.

**Final state:** 74 test classes, 358 tests, 0 failures, 0 skipped, on a forced full rerun after
Task 6 — migration and database tests included, not skipped.

## Self-review notes

**Spec coverage.** §3.2 and §4.1 capture sets → Task 2's `Fish`/`Livestock`. §3.4 and §4.3 feed signals → the mandatory `feedAffordability` in Task 2, consumed by the ML service per the design doc's table. §4.2's vet access and losses → captured in Task 2's `Livestock`. §5's "same pipeline, same scale" → Tasks 3 and 4; its "do NOT build separate scoring" is honoured by there being no scorer, and now no derivation, in this plan at all. §2's mixed farmers → multiple `farms` rows of different types under one farmer, which needs no code because `farms` is already 1:N. §6's timing → the first Global Constraint.

**What the retirement of `farmers_ml_profiles` removed.** An earlier draft of this plan had seven tasks: ML-owner coordination, a `tenant_id` + RLS migration on that table, a domain model, a port, an adapter, a roll-up with a TLU map, and the wiring. All of it existed to write a table scheduled for deletion. The capture half is unchanged; only the derivation went. The TLU factors and the worst-answer rule survive as written specification in the design doc rather than as Kotlin.

**Not covered, deliberately.** §5's phone-follow-up cycle ("phone updates track losses and feed status each cycle") is a recurring-survey feature, not a registration one. §3.1's species list is captured as an enum but nothing scores on species — the model's business.

**Gap that was closed instead of accepted.** This section originally listed silently-dropped unknown keys as an accepted risk. On writing the code that looked wrong for a field nothing reads back, so `parse` now reads strictly — see *Deviations during execution*.

**Gap that was found and closed during execution.** The plan as written had no test that touched Postgres, which left two changes uncovered: `FarmRepositoryAdapter`'s `details` ↔ `Json` mapping, and the `farms` json_build_object projection in `FarmerR2dbcRepository` — a hand-written SQL string inside a `@Query`, where a wrong column name compiles and passes every mocked test in this plan. `FarmProductionTypeDatabaseTest` closes both against the scratch database, in the shape `RegistrationDraftRepositoryDatabaseTest` established. It also pins the thing the migration's default exists for: a row inserted the pre-V47 way reads back as `CROP` with `details` null.
