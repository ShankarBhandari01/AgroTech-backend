# Tenant Code Implementation Plan (Plan 1 of 2)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Give every tenant a short, globally-unique, immutable `code` (e.g. `FX`), defaulted from its slug — the prerequisite that Plan 2's user reference numbers (`FX-FRM-000123`) will embed.

**Architecture:** Add a `code` column to `tenants` (V22 migration + slug-derived backfill), thread it through the tenant entity/model/adapter and the two existing create paths, and expose it on tenant read responses. A pure `TenantCode` helper owns the slug→code derivation so the runtime and the migration stay consistent. Code is set once at creation and never edited (out of scope), so it is safe for reference numbers to store the formatted string denormalized.

**Tech Stack:** Kotlin, Spring WebFlux, R2DBC (Postgres), Flyway, JUnit 5 + MockK.

Design source: `docs/superpowers/specs/2026-08-04-user-reference-number-design.md` (see "Tenant component" + "Implementation sequencing").

## Global Constraints

- **Build/test command** (no `gradlew` wrapper script exists): `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain <task>` — e.g. `compileKotlin`, `compileTestKotlin`, `test`.
- **Code format:** `^[A-Z0-9]{2,6}$` — uppercase alphanumeric, **no hyphens** (the reference-number format `CODE-PREFIX-SEQ` parses by splitting on `-`), globally **UNIQUE**, **immutable** after creation.
- **Default derivation:** uppercase the slug, strip non-alphanumerics, take the first 4 chars; on collision append the smallest positive integer that makes it unique.
- **Migrations** are numbered sequentially; the next free number is **V22**. This repo has no per-migration integration tests — migrations are verified by Flyway applying cleanly on app start (matching V17–V21).
- **Enum columns** use the `CAST(:x AS enum_type)` pattern in raw queries (see `TenantR2dbcRepository`); `code` is a plain `VARCHAR`, so no cast needed.
- **Commit trailer:** end every commit message with `Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>`.
- Branch is `kotlin` (feature branch; do not target `master`).

## File Structure

- **Create** `src/main/kotlin/com/farmerxential/agri/modules/tenant/domain/model/TenantCode.kt` — pure derivation helper (`defaultFromSlug`).
- **Create** `src/test/kotlin/com/farmerxential/agri/tenant/TenantCodeTest.kt` — unit tests for the helper.
- **Create** `src/main/resources/db/migration/V22__add_tenant_code.sql` — column, slug-derived backfill, NOT NULL, UNIQUE.
- **Modify** `.../tenant/data/entity/TenantEntity.kt` — add `code` column.
- **Modify** `.../tenant/domain/model/Tenant.kt` — add `code`.
- **Modify** `.../tenant/data/repository/TenantR2dbcRepository.kt` — add `findByCode`; add `code` to `insertTenant`.
- **Modify** `.../tenant/data/repository/TenantRepositoryAdapter.kt` — map `code`; expose `findByCode`, updated `insertTenant`.
- **Modify** `.../tenant/domain/port/TenantRepositoryPort.kt` — `findByCode`, updated `insertTenant` signature.
- **Modify** `.../tenant/dto/request/CreateTenantRequest.kt` — optional `code`.
- **Modify** `.../tenant/dto/request/TenantManagementRequests.kt` — optional `code` on `CreateTenantManageRequest`.
- **Modify** `.../tenant/domain/usecase/TenantService.kt` — derive/validate + pass `code`.
- **Modify** `.../tenant/domain/usecase/TenantManagementService.kt` — derive/validate + pass `code`; add `code` to `toSummary`.
- **Modify** `.../tenant/dto/response/TenantManageSummary.kt` — add `code`.
- **Modify** `src/test/kotlin/com/farmerxential/agri/tenant/TenantServiceTest.kt` — new `insertTenant` arity + code assertions.

---

### Task 1: `TenantCode` derivation helper

Pure, dependency-free slug→code logic, shared by the runtime create paths and mirrored by the migration. Isolated so it can be unit-tested with no DB.

**Files:**
- Create: `src/main/kotlin/com/farmerxential/agri/modules/tenant/domain/model/TenantCode.kt`
- Test: `src/test/kotlin/com/farmerxential/agri/tenant/TenantCodeTest.kt`

**Interfaces:**
- Consumes: nothing.
- Produces:
  - `object TenantCode`
  - `fun TenantCode.defaultFromSlug(slug: String): String` — uppercase, alnum-only, first 4 chars (may be shorter for short slugs; never empty for a non-empty alnum slug).
  - `fun TenantCode.isValid(code: String): Boolean` — matches `^[A-Z0-9]{2,6}$`.
  - `fun TenantCode.withSuffix(base: String, n: Int): String` — `base + n` (used to de-duplicate; e.g. `withSuffix("FARM", 1)` → `"FARM1"`).

- [ ] **Step 1: Write the failing test**

Create `src/test/kotlin/com/farmerxential/agri/tenant/TenantCodeTest.kt`:

```kotlin
package com.farmerxential.agri.tenant

import com.farmerxential.agri.modules.tenant.domain.model.TenantCode
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TenantCodeTest {

    @Test
    fun `defaultFromSlug uppercases, strips non-alphanumerics, and takes first 4 chars`() {
        assertEquals("FARM", TenantCode.defaultFromSlug("farmerxential-org"))
        assertEquals("KADU", TenantCode.defaultFromSlug("kaduna-agri"))
    }

    @Test
    fun `defaultFromSlug keeps short slugs as-is`() {
        assertEquals("FX", TenantCode.defaultFromSlug("fx"))
    }

    @Test
    fun `isValid enforces 2-6 uppercase alphanumerics with no hyphen`() {
        assertTrue(TenantCode.isValid("FX"))
        assertTrue(TenantCode.isValid("FARM1"))
        assertFalse(TenantCode.isValid("F"))            // too short
        assertFalse(TenantCode.isValid("TOOLONG7"))     // too long
        assertFalse(TenantCode.isValid("FX-1"))         // hyphen
        assertFalse(TenantCode.isValid("fx"))           // lowercase
    }

    @Test
    fun `withSuffix appends the integer to the base`() {
        assertEquals("FARM1", TenantCode.withSuffix("FARM", 1))
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain compileTestKotlin`
Expected: FAIL — `TenantCode` unresolved reference.

- [ ] **Step 3: Write the helper**

Create `src/main/kotlin/com/farmerxential/agri/modules/tenant/domain/model/TenantCode.kt`:

```kotlin
package com.farmerxential.agri.modules.tenant.domain.model

/**
 * Slug -> tenant code derivation, kept pure so the runtime create paths and the V22 backfill
 * migration produce codes the same way. A tenant code is 2-6 uppercase alphanumerics, no hyphens
 * (the reference-number format CODE-PREFIX-SEQ splits on '-'), and globally unique.
 */
object TenantCode {
    private val VALID = Regex("^[A-Z0-9]{2,6}$")

    /** Default code from a slug: uppercase, alphanumerics only, first 4 chars. */
    fun defaultFromSlug(slug: String): String =
        slug.uppercase().filter { it.isLetterOrDigit() }.take(4)

    fun isValid(code: String): Boolean = VALID.matches(code)

    /** Deterministic de-duplication suffix: base + n (e.g. "FARM" + 1 -> "FARM1"). */
    fun withSuffix(base: String, n: Int): String = "$base$n"
}
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain test --tests "com.farmerxential.agri.tenant.TenantCodeTest"`
Expected: PASS (4 tests).

- [ ] **Step 5: Commit**

```bash
git add src/main/kotlin/com/farmerxential/agri/modules/tenant/domain/model/TenantCode.kt \
        src/test/kotlin/com/farmerxential/agri/tenant/TenantCodeTest.kt
git commit -m "feat(tenant): pure slug->code derivation helper

Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>"
```

---

### Task 2: V22 migration — add + backfill `tenants.code`

Adds the column, backfills existing tenants a unique slug-derived code, then enforces `NOT NULL` + `UNIQUE`. The backfill mirrors `TenantCode.defaultFromSlug` (uppercase, alnum, first 4) and de-duplicates collisions with a `row_number` suffix.

**Files:**
- Create: `src/main/resources/db/migration/V22__add_tenant_code.sql`

**Interfaces:**
- Consumes: existing `tenants` table (has `slug`).
- Produces: `tenants.code VARCHAR(6) NOT NULL UNIQUE`, populated for all existing rows.

- [ ] **Step 1: Write the migration**

Create `src/main/resources/db/migration/V22__add_tenant_code.sql`:

```sql
-- Short, globally-unique, immutable tenant code (e.g. "FX"). Leads the user reference number
-- format CODE-PREFIX-SEQ (see V23) so it must contain no hyphens. Backfilled from the slug:
-- uppercase, alphanumerics only, first 4 chars; collisions get the smallest numeric suffix.
-- Mirrors TenantCode.defaultFromSlug so runtime-created and backfilled codes agree.
ALTER TABLE tenants ADD COLUMN IF NOT EXISTS code VARCHAR(6);

WITH base AS (
    SELECT id,
           left(upper(regexp_replace(slug, '[^a-zA-Z0-9]', '', 'g')), 4) AS raw
    FROM tenants
    WHERE code IS NULL
),
deduped AS (
    SELECT id, raw,
           row_number() OVER (PARTITION BY raw ORDER BY id) AS rn
    FROM base
)
UPDATE tenants t
SET code = CASE WHEN d.rn = 1 THEN d.raw ELSE d.raw || (d.rn - 1)::text END
FROM deduped d
WHERE t.id = d.id;

ALTER TABLE tenants ALTER COLUMN code SET NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS ux_tenants_code ON tenants (code);
```

- [ ] **Step 2: Verify the migration applies cleanly**

This repo has no migration integration tests; Flyway runs migrations on app start. Verify against the local Postgres (`agrotech` db, user/pw `postgres` — see the repo build memory):

Run:
```bash
psql "postgresql://postgres:postgres@localhost:5432/agrotech" \
  -f src/main/resources/db/migration/V22__add_tenant_code.sql
psql "postgresql://postgres:postgres@localhost:5432/agrotech" \
  -c "SELECT slug, code FROM tenants ORDER BY code;"
```
Expected: no SQL errors; every tenant row shows a non-null 2–6 char uppercase alnum `code`, all distinct. (If Postgres isn't running locally, instead confirm the app boots with Flyway applying V22 without error.)

- [ ] **Step 3: Commit**

```bash
git add src/main/resources/db/migration/V22__add_tenant_code.sql
git commit -m "feat(tenant): V22 add + backfill tenants.code

Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>"
```

---

### Task 3: Thread `code` through the entity, repository, and both create paths

Add `code` to the entity/model/adapter, add a `findByCode` lookup, extend `insertTenant` to write `code`, add an optional `code` to both create requests, and have both create services resolve a final code (validate an explicit one; otherwise derive from slug and suffix until unique). `updateTenantRow` is intentionally left untouched — it never sets `code`, keeping the code immutable across updates.

**Files:**
- Modify: `.../tenant/data/entity/TenantEntity.kt`
- Modify: `.../tenant/domain/model/Tenant.kt`
- Modify: `.../tenant/data/repository/TenantR2dbcRepository.kt`
- Modify: `.../tenant/data/repository/TenantRepositoryAdapter.kt`
- Modify: `.../tenant/domain/port/TenantRepositoryPort.kt`
- Modify: `.../tenant/dto/request/CreateTenantRequest.kt`
- Modify: `.../tenant/dto/request/TenantManagementRequests.kt`
- Modify: `.../tenant/domain/usecase/TenantService.kt`
- Modify: `.../tenant/domain/usecase/TenantManagementService.kt`
- Test: `src/test/kotlin/com/farmerxential/agri/tenant/TenantServiceTest.kt`

**Interfaces:**
- Consumes (from Task 1): `TenantCode.defaultFromSlug`, `TenantCode.isValid`, `TenantCode.withSuffix`.
- Produces:
  - `TenantEntity.code: String`, `Tenant.code: String`
  - `TenantRepositoryPort.findByCode(code: String): Tenant?`
  - `TenantRepositoryPort.insertTenant(name, slug, code, status, type): Tenant` (new `code` param, 3rd position)
  - `TenantService.resolveTenantCode(requestedCode: String?, slug: String): String` (private helper) and equivalent in `TenantManagementService`.

- [ ] **Step 1: Write the failing tests**

Replace the body of `src/test/kotlin/com/farmerxential/agri/tenant/TenantServiceTest.kt` `createTenant` test and add two more. Full file:

```kotlin
package com.farmerxential.agri.tenant

import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import com.farmerxential.agri.modules.tenant.domain.port.TenantRepositoryPort
import com.farmerxential.agri.modules.tenant.dto.request.CreateTenantRequest
import com.farmerxential.agri.modules.tenant.domain.usecase.TenantService
import com.farmerxential.agri.modules.tenant.domain.usecase.TenantServiceImpl
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID

class TenantServiceTest {

    private lateinit var tenantRepository: TenantRepositoryPort
    private lateinit var tenantService: TenantService

    @BeforeEach
    fun setUp() {
        tenantRepository = mockk()
        tenantService = TenantServiceImpl(tenantRepository)
    }

    @Test
    fun `createTenant derives a unique code from the slug when none supplied`() = runTest {
        val name = "Kaduna Agriculture Board"
        val slug = "kaduna-agri"
        val codeSlot = slot<String>()
        coEvery { tenantRepository.findBySlug(slug) } returns null
        coEvery { tenantRepository.findByCode(any()) } returns null
        coEvery {
            tenantRepository.insertTenant(name, slug, capture(codeSlot), any(), any())
        } answers { Tenant(id = UUID.randomUUID(), name = name, slug = slug, code = codeSlot.captured) }

        val result = tenantService.createTenant(CreateTenantRequest(name, slug))

        assertEquals("KADU", result.code)   // upper(alnum(slug))[:4]
        coVerify(exactly = 1) { tenantRepository.insertTenant(name, slug, "KADU", any(), any()) }
    }

    @Test
    fun `createTenant suffixes the code on collision`() = runTest {
        val name = "Kaduna Two"
        val slug = "kaduna-two"
        coEvery { tenantRepository.findBySlug(slug) } returns null
        // "KADU" taken, "KADU1" free
        coEvery { tenantRepository.findByCode("KADU") } returns
            Tenant(id = UUID.randomUUID(), name = "x", slug = "x", code = "KADU")
        coEvery { tenantRepository.findByCode("KADU1") } returns null
        coEvery { tenantRepository.insertTenant(any(), any(), any(), any(), any()) } answers {
            Tenant(id = UUID.randomUUID(), name = name, slug = slug, code = thirdArg())
        }

        val result = tenantService.createTenant(CreateTenantRequest(name, slug))

        assertEquals("KADU1", result.code)
    }

    @Test
    fun `createTenant rejects an explicit code already in use`() = runTest {
        val slug = "lagos-agri"
        coEvery { tenantRepository.findBySlug(slug) } returns null
        coEvery { tenantRepository.findByCode("FX") } returns
            Tenant(id = UUID.randomUUID(), name = "x", slug = "x", code = "FX")

        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking {
                tenantService.createTenant(CreateTenantRequest("Lagos", slug, code = "FX"))
            }
        }
    }
}
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain compileTestKotlin`
Expected: FAIL — `Tenant(... code = ...)` unresolved, `findByCode` unresolved, `insertTenant` arity mismatch, `CreateTenantRequest(... code = ...)` unresolved.

- [ ] **Step 3: Add `code` to the entity, model, and adapter mapping**

In `.../tenant/data/entity/TenantEntity.kt`, add after the `slug` column:

```kotlin
    @Column("code")
    val code: String,
```

In `.../tenant/domain/model/Tenant.kt`, add after `slug`:

```kotlin
    val code: String,
```

In `.../tenant/data/repository/TenantRepositoryAdapter.kt`, update `toDomain`:

```kotlin
    private fun TenantEntity.toDomain() = Tenant(
        id = id, name = name, slug = slug, code = code, status = status, type = type,
        createdAt = createdAt, updatedAt = updatedAt
    )
```

- [ ] **Step 4: Add `findByCode` and `code` to `insertTenant` in the repository + port + adapter**

In `.../tenant/data/repository/TenantR2dbcRepository.kt`, add a finder and update `insertTenant`:

```kotlin
    suspend fun findByCode(code: String): TenantEntity?
```

```kotlin
    @Query(
        """
        INSERT INTO tenants (name, slug, code, status, type)
        VALUES (:name, :slug, :code, CAST(:status AS tenant_status), CAST(:type AS tenant_type))
        RETURNING *
    """
    )
    suspend fun insertTenant(name: String, slug: String, code: String, status: String, type: String): TenantEntity
```

In `.../tenant/domain/port/TenantRepositoryPort.kt`, add/replace:

```kotlin
    suspend fun findByCode(code: String): Tenant?
    suspend fun insertTenant(name: String, slug: String, code: String, status: String, type: String): Tenant
```

In `.../tenant/data/repository/TenantRepositoryAdapter.kt`, add/replace:

```kotlin
    override suspend fun findByCode(code: String): Tenant? = repository.findByCode(code)?.toDomain()

    override suspend fun insertTenant(name: String, slug: String, code: String, status: String, type: String): Tenant =
        repository.insertTenant(name, slug, code, status, type).toDomain()
```

- [ ] **Step 5: Add optional `code` to both create requests**

In `.../tenant/dto/request/CreateTenantRequest.kt`, add after `slug`:

```kotlin
    @field:Pattern(
        regexp = "^[A-Z0-9]{2,6}$",
        message = "Code must be 2-6 uppercase letters or digits"
    )
    val code: String? = null,
```
(`@field:Pattern` on a null value passes validation, so an omitted code is allowed.)

In `.../tenant/dto/request/TenantManagementRequests.kt`, add `val code: String? = null` to `CreateTenantManageRequest` (leave `UpdateTenantManageRequest` untouched — code is immutable).

- [ ] **Step 6: Resolve + pass the code in both create services**

In `.../tenant/domain/usecase/TenantService.kt`, add the import `import com.farmerxential.agri.modules.tenant.domain.model.TenantCode`, resolve the code, and pass it:

```kotlin
    override suspend fun createTenant(request: CreateTenantRequest): Tenant {
        val existing = tenantRepository.findBySlug(request.slug.lowercase(getDefault()))
        if (existing != null) {
            throw IllegalArgumentException("Tenant with slug ${request.slug} already exists")
        }
        val code = resolveTenantCode(request.code, request.slug)
        return tenantRepository.insertTenant(
            request.name, request.slug, code, TenantStatus.ACTIVE.name, request.type.name
        )
    }

    /**
     * An explicit code must be valid and free; otherwise derive TenantCode.defaultFromSlug and append
     * the smallest numeric suffix until it is unique.
     */
    private suspend fun resolveTenantCode(requestedCode: String?, slug: String): String {
        if (requestedCode != null) {
            require(TenantCode.isValid(requestedCode)) { "Invalid tenant code: $requestedCode" }
            if (tenantRepository.findByCode(requestedCode) != null) {
                throw IllegalArgumentException("Tenant code $requestedCode is already in use")
            }
            return requestedCode
        }
        val base = TenantCode.defaultFromSlug(slug)
        if (tenantRepository.findByCode(base) == null) return base
        var n = 1
        while (tenantRepository.findByCode(TenantCode.withSuffix(base, n)) != null) n++
        return TenantCode.withSuffix(base, n)
    }
```

In `.../tenant/domain/usecase/TenantManagementService.kt`, do the same in its `createTenant`: derive `val code = resolveTenantCode(request.code, slug)` (add an identical private `resolveTenantCode` helper and the `TenantCode` import) and pass `code` into `insertTenant(request.name, slug, code, TenantStatus.ACTIVE.name, request.type.name)`.

- [ ] **Step 7: Run the tests to verify they pass**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain test --tests "com.farmerxential.agri.tenant.TenantServiceTest"`
Expected: PASS (3 tests).

- [ ] **Step 8: Compile everything to catch other broken `Tenant(...)` / `insertTenant(...)` callers**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain compileTestKotlin`
Expected: BUILD SUCCESSFUL. If any other test constructs `Tenant(...)` positionally or mocks the old `insertTenant` arity, fix those call sites to include `code` (they will surface here).

- [ ] **Step 9: Commit**

```bash
git add src/main/kotlin/com/farmerxential/agri/modules/tenant \
        src/test/kotlin/com/farmerxential/agri/tenant/TenantServiceTest.kt
git commit -m "feat(tenant): thread immutable code through create paths

Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>"
```

---

### Task 4: Expose `code` on tenant read responses

Surface the new `code` on the admin tenant management summary so the frontend can display it.

**Files:**
- Modify: `.../tenant/dto/response/TenantManageSummary.kt`
- Modify: `.../tenant/domain/usecase/TenantManagementService.kt` (the `toSummary` mapper)
- Test: `src/test/kotlin/com/farmerxential/agri/tenant/TenantServiceTest.kt` is unaffected; add a focused mapper assertion if a `TenantManagementService` test exists, otherwise rely on compilation.

**Interfaces:**
- Consumes (from Task 3): `Tenant.code`.
- Produces: `TenantManageSummary.code: String`.

- [ ] **Step 1: Add `code` to the summary DTO**

In `.../tenant/dto/response/TenantManageSummary.kt`, add after `slug`:

```kotlin
    val code: String,
```

- [ ] **Step 2: Populate it in the mapper**

In `.../tenant/domain/usecase/TenantManagementService.kt`, update `toSummary`:

```kotlin
    private fun Tenant.toSummary(usersCount: Long) = TenantManageSummary(
        id = id!!,
        name = name,
        slug = slug,
        code = code,
        status = status,
        type = type,
        createdAt = createdAt,
        updatedAt = updatedAt,
        usersCount = usersCount
    )
```

- [ ] **Step 3: Compile to confirm the mapper and DTO agree**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain compileKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Run the full suite**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain test`
Expected: BUILD SUCCESSFUL (no regressions).

- [ ] **Step 5: Commit**

```bash
git add src/main/kotlin/com/farmerxential/agri/modules/tenant
git commit -m "feat(tenant): expose code on tenant management summary

Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>"
```

---

## Done criteria

- `tenants.code` exists, is `NOT NULL` + `UNIQUE`, and every existing tenant has a valid backfilled code.
- New tenants (both `TenantService` and `TenantManagementService` create paths) get a valid, unique code — explicit-and-validated or slug-derived-and-suffixed.
- `code` is never changed by any update path (immutable).
- `code` is visible on the tenant management summary.
- Full test suite green.

This unblocks **Plan 2 — Reference numbers** (`docs/superpowers/plans/` — to be written next), which embeds `tenants.code` in `CODE-PREFIX-SEQ` user reference numbers.
