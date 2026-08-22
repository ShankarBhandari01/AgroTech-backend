# Production Unit Administration Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Status:** built and verified, both halves. See *Execution status* at the end.

**Goal:** An admin workspace for everything a farmer produces — the crops reference list, and every crop plot, fish pond and livestock holding in the tenant — with list, filter, detail, edit and delete.

**Architecture:** Two backend surfaces and one new route. Crops gain CRUD mirroring `specialties`, the existing global-reference-table precedent. Production units gain a tenant-wide read/mutate controller under `modules/users/farms`, because a farm is already that module's aggregate. The frontend gets `/dashboard/production` with four sub-tabs over those endpoints.

**Tech Stack:** Kotlin 2.0, Spring WebFlux + coroutines, R2DBC/Postgres, Flyway, JUnit 5 + MockK, AssertJ; Next.js App Router, TanStack Query, Tailwind.

**Spec:** this document. Builds directly on `2026-08-22-production-units-storage-analysis.md` (V47/V48).

## Global Constraints

- **Do not commit.** Every task ends at a green test run.
- **Reuse existing permissions — no new permission rows.** `Authz.CROPS_READ` / `CROPS_MANAGE` and `Authz.FARMERS_READ` / `FARMERS_UPDATE` / `FARMERS_DELETE` already exist and are already granted. Adding `farms:*` would need a migration *and* every existing admin role updated, or admins silently lose the page.
- **One TOP-LEVEL type per file**, `domain/` must not import `data/` — `ArchitectureRulesTest` rules 3 and 6.
- **No new feature edges.** Everything backend lives in `modules/crops` or `modules/users/farms`, both of which already exist in the baseline.
- **Build:** `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain`, `JAVA_HOME` on **JDK 21** (the default here is 25, which Gradle 8.8 rejects).
- **Migration tests need PostgreSQL 17** with `MIGRATION_TEST_JDBC_URL` set, or they skip and assert nothing.
- **Frontend:** `npx tsc --noEmit` and `npx eslint` must be clean; `npx next build` before calling it done.

## What exists, and what is missing

| Surface | Today | Needed |
| --- | --- | --- |
| `GET /admin-dashboard/crops` | Exists, `CROPS_READ` | — |
| Crop create / rename / delete | **Nothing.** `CropService` is `getAllCrops()`; `CropRepositoryPort` is `findAll()` | All three |
| Farms read | Only nested in the ranked-farmer projection | A tenant-wide list with filters |
| Farms mutate | Only `saveFarmsForFarmer`, nested inside a farmer payload | Update and delete one unit |
| Fish / livestock | Written and read as part of a `Farm` | Reached through the farm, see below |

## Decisions taken

| Decision | Choice | Rationale |
| --- | --- | --- |
| Crops CRUD shape | Mirror `SpecialtiesApi` exactly | Same kind of object (a global reference list), same gating, same DTO shape. A second pattern for the same job is how two admin screens end up behaving differently |
| **There is no standalone "fish unit"** | Fish and livestock are edited *through* their farm | `fish_units.farm_id` and `livestock_holdings.farm_id` are the primary keys — a pond cannot exist without the farm row that locates it. "Fish unit management" is the production-units list filtered to `FISH`, with the pond editable inside the farm's detail view |
| **No "create a farm" button** | Farms are created by registering or editing a farmer | `farms.farmer_profile_id` is `NOT NULL`. A farm with no farmer is not a thing the schema can hold, and inventing an owner-picker duplicates the registration flow |
| Delete a crop that is in use | Refuse with a count, do not cascade | `farm_crops.crop_id` and `crop_health.crop_id` are foreign keys with no `ON DELETE`. Cascading would silently erase what farmers recorded; refusing tells the admin what to fix |
| Where it lives | New route `/dashboard/production`, four sub-tabs | The literal ask was "a new tab", and `/dashboard/users` is where tabs live — but that page is People & Directory and already carries five. Crops and ponds are not users |
| Tenant scoping of `crops` | Unchanged: global | Called out below rather than silently accepted |

### The one thing to know before starting

**`crops` is global reference data — no `tenant_id`, no RLS.** A crop created by one tenant's admin
appears in every tenant's picker, and one deleted by them disappears from everyone's.

That is not a regression this plan introduces; it is exactly how `specialties` and `regions` already
work, and the gate is `MANAGERS` (ADMIN/SUPER_ADMIN/OFFICE_USER/OWNER), so it is not open to field
staff. It is written down here because "admin can manage crops" reads like a per-tenant capability
and is not one. If crops must become per-tenant, that is a schema change (`tenant_id` + the V36
policy pair + a decision about what `crop_health.crop_id` then means) and belongs in its own plan
before this one ships.

---

### Task 1: Crop create, rename and delete

**Files:**
- Modify: `modules/crops/domain/usecase/CropService.kt`, `CropServiceImpl.kt`
- Modify: `modules/crops/domain/port/CropRepositoryPort.kt`
- Modify: `modules/crops/data/repository/CropRepositoryAdapter.kt`, `CropR2dbcRepository.kt`
- Modify: `modules/crops/controller/CropsApi.kt`, `controller/impl/CropsController.kt`
- Create: `modules/crops/dto/request/CreateCropRequest.kt`, `UpdateCropRequest.kt`
- Test: `app/src/test/kotlin/com/farmerxential/agri/crops/CropServiceTest.kt`

**Interfaces:**
- Produces:
  - `CropService`: `suspend fun create(name: String): Crop`, `suspend fun rename(id: UUID, name: String): Crop`, `suspend fun delete(id: UUID)`
  - `CropRepositoryPort`: `suspend fun findByNameIgnoreCase(name: String): Crop?`, `suspend fun save(crop: Crop): Crop`, `suspend fun deleteById(id: UUID)`, `suspend fun usageCount(id: UUID): Long`
  - `POST /admin-dashboard/crops`, `PATCH /admin-dashboard/crops/{id}`, `DELETE /admin-dashboard/crops/{id}`, all `@PreAuthorize(Authz.CROPS_MANAGE)`

- [ ] **Step 1: Write the failing test**

```kotlin
package com.farmerxential.agri.crops

import com.farmerxential.agri.modules.crops.domain.model.Crop
import com.farmerxential.agri.modules.crops.domain.port.CropRepositoryPort
import com.farmerxential.agri.modules.crops.domain.usecase.CropServiceImpl
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

/**
 * Crops are shared reference data that farms and crop-health rows point at by id, so the two things
 * worth asserting are that a duplicate never gets created and that one in use never gets deleted.
 */
class CropServiceTest {

    private val repository = mockk<CropRepositoryPort>()
    private val service = CropServiceImpl(repository)

    @Test
    fun `a crop that already exists under different casing is not created twice`() = runBlocking {
        val existing = Crop(id = UUID.randomUUID(), name = "Maize")
        coEvery { repository.findByNameIgnoreCase("  maize ") } returns existing

        // Returns the existing row rather than throwing: the admin's intent — "there should be a
        // maize" — is already satisfied, and a duplicate would split every count that groups by crop.
        assertThat(service.create("  maize ")).isEqualTo(existing)
        coVerify(exactly = 0) { repository.save(any()) }
    }

    @Test
    fun `a crop is stored trimmed`() = runBlocking {
        coEvery { repository.findByNameIgnoreCase(any()) } returns null
        coEvery { repository.save(any()) } answers { firstArg() }

        assertThat(service.create("  Sorghum  ").name).isEqualTo("Sorghum")
    }

    @Test
    fun `a blank name is refused`() {
        assertThatThrownBy { runBlocking { service.create("   ") } }
            .isInstanceOf(ResponseStatusException::class.java)
    }

    @Test
    fun `a crop in use cannot be deleted, and the error says how many`() {
        val id = UUID.randomUUID()
        coEvery { repository.usageCount(id) } returns 7

        assertThatThrownBy { runBlocking { service.delete(id) } }
            .isInstanceOf(ResponseStatusException::class.java)
            .hasMessageContaining("7")

        coVerify(exactly = 0) { repository.deleteById(id) }
    }

    @Test
    fun `an unused crop is deleted`() = runBlocking {
        val id = UUID.randomUUID()
        coEvery { repository.usageCount(id) } returns 0
        coEvery { repository.deleteById(id) } returns Unit

        service.delete(id)

        coVerify(exactly = 1) { repository.deleteById(id) }
    }
}
```

- [ ] **Step 2: Run it and watch it fail** — `--tests '*CropServiceTest*'`; expected FAIL, `create` unresolved.

- [ ] **Step 3: Extend the port and adapter**

`usageCount` is one query across both referencing tables — the count the refusal message needs:

```kotlin
    @Query("""
        SELECT (SELECT count(*) FROM farm_crops  WHERE crop_id = :id)
             + (SELECT count(*) FROM crop_health WHERE crop_id = :id)
    """)
    suspend fun usageCount(id: UUID): Long
```

- [ ] **Step 4: Implement the service**

```kotlin
    override suspend fun create(name: String): Crop {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "A crop needs a name")
        }
        // Idempotent by name: the admin's intent is "there should be a maize", and a second row
        // would split every count that groups by crop and put two identical chips in the picker.
        return repository.findByNameIgnoreCase(trimmed) ?: repository.save(Crop(name = trimmed))
    }

    override suspend fun delete(id: UUID) {
        val inUse = repository.usageCount(id)
        if (inUse > 0) {
            throw ResponseStatusException(
                HttpStatus.CONFLICT,
                "This crop is recorded against $inUse farm(s) or crop-health row(s). " +
                    "Reassign them before deleting it."
            )
        }
        repository.deleteById(id)
    }
```

Refusing rather than cascading is the whole point: `farm_crops` is what a field agent recorded a
farmer as growing, and `crop_health` is measured data. Neither is ours to erase because a name was
tidied.

- [ ] **Step 5: Add the three endpoints**, mirroring `SpecialtiesApi` — same annotations, same
  `ApiResponse<T>` envelope, `@PreAuthorize(Authz.CROPS_MANAGE)` on each mutation.

- [ ] **Step 6: Run the test and the suite.**

---

### Task 2: A tenant-wide production-unit list

**Files:**
- Create: `modules/users/farms/controller/ProductionUnitApi.kt` + `controller/impl/ProductionUnitController.kt`
- Create: `modules/users/farms/dto/response/ProductionUnitRow.kt`
- Modify: `FarmService` / `FarmServiceImpl`, `FarmRepositoryPort`, `FarmRepositoryAdapter`, `FarmR2dbcRepository`
- Test: `app/src/test/kotlin/com/farmerxential/agri/farms/ProductionUnitListDatabaseTest.kt`

**Interfaces:**
- Produces: `GET /admin-dashboard/production-units?type=&state=&lga=&search=&page=&limit=`, `@PreAuthorize(Authz.FARMERS_READ)`, returning `ApiResponse<PaginatedProductionUnits>`.
- `ProductionUnitRow`: `id`, `productionType`, `farmerProfileId`, `farmerName`, `state`, `lga`, `location`, `farmSize`, `photoVerified`, plus a one-line `summary` per type (crop names, or `"2 ponds · CATFISH, TILAPIA"`, or `"12 goats, 40 poultry"`).

- [ ] **Step 1: Write the failing test** — a DB-backed test in the shape of
  `FarmProductionUnitDatabaseTest`: seed a tenant with one plot, one pond and one holding, then
  assert the list returns three rows, that `type=FISH` returns one, and that a second tenant's units
  never appear.

- [ ] **Step 2: Run it and watch it fail.**

- [ ] **Step 3: Write the query.** One statement joining `farms` to `users` for the farmer's name and
  aggregating each type's summary, in the shape the ranked-farmer projection already uses. RLS scopes
  it to the tenant; there is no `tenant_id` predicate to forget.

- [ ] **Step 4: Controller + service**, then run the suite.

---

### Task 3: Edit and delete one production unit

**Files:**
- Modify: `ProductionUnitApi` (+ impl), `FarmService`, `FarmServiceImpl`
- Test: `app/src/test/kotlin/com/farmerxential/agri/farms/ProductionUnitMutationTest.kt`

**Interfaces:**
- Produces: `PATCH /admin-dashboard/production-units/{id}` (`FARMERS_UPDATE`) taking the existing
  `FarmRequest`; `DELETE /admin-dashboard/production-units/{id}` (`FARMERS_DELETE`).

- [ ] **Step 1: Write the failing test.** Three cases: an edit re-validates its type/payload pairing
  exactly as registration does; deleting a farm removes its child rows; and a farm from another
  tenant is a 404, not a 403 — an admin should not learn that another tenant's farm id exists.

- [ ] **Step 2: Run it and watch it fail.**

- [ ] **Step 3: Implement.** Reuse `saveFarmsForFarmer`'s validation rather than re-deriving it —
  that method is already the one place both registration and the edit flow route through, and a
  second copy of the rules is how the two paths drift. Delete is one statement: `farms` cascades into
  `farm_crops`, `fish_units`, `fish_unit_species`, `livestock_holdings`, `livestock_animals`.

- [ ] **Step 4: Run the suite**, then update `docs/API_REFERENCE.md` with all five endpoints.

---

### Task 4: The crops management tab

**Files (frontend):**
- Create: `src/app/dashboard/production/page.tsx`, `components/CropsTab.tsx`
- Modify: `src/lib/services/dashboard-api.service.ts` (create/rename/delete), `src/lib/queries/crops/crops.ts` (mutations), `src/lib/queries/query-keys.ts`
- Modify: `src/components/Sidebar.tsx`

- [ ] **Step 1: Add the mutations** — `useCreateCropMutation`, `useRenameCropMutation`,
  `useDeleteCropMutation`, each invalidating `queryKeys.crops.list()` so the registration picker
  updates without a reload. It reads the same query.

- [ ] **Step 2: Build the tab** — a table of crops with inline rename, an add field, and delete.
  Delete surfaces the backend's 409 message verbatim ("recorded against 7 farms…"): the count is the
  useful part, and inventing a friendlier wording would hide it.

- [ ] **Step 3: Gate it** — `PermissionGuard` on `crops:manage` for the mutations, `crops:read` for
  the list, matching how the rest of the dashboard gates.

- [ ] **Step 4: `tsc --noEmit`, `eslint`, `next build`.**

---

### Task 5: The production-units tab

**Files (frontend):**
- Create: `components/ProductionUnitsTab.tsx`, `components/ProductionUnitDetail.tsx`
- Create: `src/lib/queries/production/production-units.ts`

- [ ] **Step 1: List with filters** — type (All / Crops / Fish / Livestock), state, LGA, search;
  server-paginated, mirroring the directory's pagination.

- [ ] **Step 2: Detail panel** — the farm's location, size, photo and mapped boundary (reuse
  `FarmSummaryCard`), plus the type-specific section. Editing opens `FarmDraftCard`, which already
  renders every field for all three types and already validates them.

- [ ] **Step 3: Delete**, behind a confirm that names what goes with it ("this pond and its 2 species
  records"). A farm's children disappear with it and that should not be a surprise.

- [ ] **Step 4: Wire the four sub-tabs** — Crops, Crop Plots, Fish, Livestock. The last three are the
  same list component with a fixed `type` filter; do not build three components.

- [ ] **Step 5: Sidebar entry** under a group, gated `anyOf` `farmers:read` / `crops:read`, matching
  how User Management is shown to anyone who can see any of its tabs.

- [ ] **Step 6: `tsc --noEmit`, `eslint`, `next build`.**

---

## Self-review notes

**Covered:** crops CRUD; a list of every production unit with filters; detail; edit; delete; admin
gating throughout, on permissions that already exist and are already granted.

**Deliberately not built:** a "create farm" button (the schema has no farm without a farmer) and
standalone fish/livestock creation (both are keyed by `farm_id`). Both are stated in *Decisions
taken* rather than left for someone to discover mid-build.

**Risk worth re-reading before starting:** crops are global, not per-tenant — see *The one thing to
know before starting*. Everything else in this plan is tenant-scoped by RLS.

**Not addressed:** bulk operations, CSV export, and an audit trail of who changed a crop list. The
activity-log machinery already exists (`AuditLogWebFilter`), so mutations will be recorded by it
without work here, but nothing in this plan surfaces that history in the UI.

---

## Execution status

**Tasks 1–3 (backend): done.** Full suite 77 classes / 376 tests / 0 failures / 0 skipped, migration
and DB tests included.

- Crop create / rename / delete, mirroring `SpecialtiesApi`. `create` is idempotent by trimmed,
  case-insensitive name; `rename` refuses a clash but allows a crop to be renamed to a new spelling of
  its own name; `delete` refuses with a count rather than cascading.
- `GET /admin-dashboard/production-units` with type/state/lga/search filters and paging, the summary
  aggregated in SQL.
- Detail, edit and delete for one unit. The edit routes through `saveFarmsForFarmer` with the id
  forced to the URL's, so the admin path cannot drift from registration and cannot be repointed at
  another row by a body id. Another tenant's unit is 404, not 403.

**Tasks 4–5 (frontend): done.** `tsc --noEmit` clean on first compile, `eslint` 0 errors, and
`next build` succeeds with `/dashboard/production` in the route list.

| File | What |
| --- | --- |
| `lib/services/dashboard-api.service.ts` | `createCrop` / `renameCrop` / `deleteCrop` |
| `lib/queries/crops/crops.ts` | three mutations, each invalidating the list the registration picker reads — so adding a crop makes it selectable with no reload |
| `lib/queries/production/production-units.ts` | list / detail / update / delete hooks |
| `lib/queries/query-keys.ts` | `productionUnits` keys, keyed on the filters |
| `app/dashboard/production/page.tsx` | five tabs, each section permission-gated separately |
| `components/CropsTab.tsx` | list, add, inline rename, delete; carries the "shared across every organisation" banner and surfaces the server's 409 count verbatim |
| `components/ProductionUnitsTab.tsx` | one component for all four list tabs, `key`ed on the tab so filters reset between them |
| `components/ProductionUnitDetail.tsx` | read-only panel; editing is deliberately the farmer's own form |
| `components/Sidebar.tsx` | Production entry under People & Directory, `anyOf` farmers:read / crops:read |

**Interruption worth recording:** the frontend directory became unreadable at the OS level part-way
through (EPERM on every read, unaffected by the sandbox, while the backend on the same path worked).
The files written before that point turned out to compile unchanged once access returned.
