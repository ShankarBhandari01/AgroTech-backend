# User Reference Numbers Implementation Plan (Plan 2 of 2)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Give every non-guest user a memorable, immutable reference number — `FX-FRM-000123` for farmers, `FX-STF-000045` for staff — assigned at registration and backfilled for existing users.

**Architecture:** A `reference_no` column on `users`, filled from a per-`(tenant, population)` atomic counter (`reference_counters`). A `ReferenceNumberService` turns (tenant, roles) into a formatted string: it derives the population (FARMER vs STAFF), looks up the tenant's `code` (from Plan 1), allocates the next sequence, and formats `<code>-<prefix>-<seq>`. `RegisterUserUseCase` calls it inside the existing registration transaction. The number is set once and never rewritten, so it's immutable for life.

**Tech Stack:** Kotlin, Spring WebFlux, R2DBC (Postgres) + `DatabaseClient`, Flyway, JUnit 5 + MockK.

Design source: `docs/superpowers/specs/2026-08-04-user-reference-number-design.md`. **Depends on Plan 1 (`tenants.code`), which is merged.**

## Global Constraints

- **Build/test command** (no `gradlew` script): `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain <task>` (`compileKotlin`, `compileTestKotlin`, `test`).
- **Format:** `<CODE>-<PREFIX>-<seq>` where PREFIX is `FRM` (farmers) or `STF` (staff), seq is zero-padded to a **minimum** of 6 digits. Example: `FX-FRM-000123`.
- **Population rule:** roles containing `FARMER` → FARMER/`FRM`; else any of `OFFICE_USER, EXTENSION_WORKER, ADMIN, SUPER_ADMIN, OWNER` → STAFF/`STF`; else (`GUEST`-only / none) → **no** reference number (`null`).
- **Immutable:** `reference_no` is written only at creation; no update path sets it.
- **Migrations** are sequential; next free number is **V23**. Verified by Flyway on boot (no per-migration test harness in this repo). Local Postgres: `postgresql://postgres:postgres@localhost:5432/agrotech`.
- **Commit trailer:** end every commit message with `Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>`.
- Branch `kotlin`.

## /auth/me is included

`CurrentUserResponse` (`GET /auth/me`) is assembled by the `get_current_user_profile` Postgres function (V4/V6). Task 8 updates that function (DROP + CREATE, since the `RETURNS TABLE` signature gains a column) so the caller's own reference number shows on `/auth/me` too. All read surfaces expose `referenceNo`.

## File Structure

- **Create** `src/main/resources/db/migration/V23__add_user_reference_no.sql` — column, counter table, backfill, unique index.
- **Create** `.../core/security/` is unrelated; the service lives in the users/auth area:
  - `.../modules/auth/domain/model/UserPopulation.kt` — population enum + role→population derivation.
  - `.../modules/auth/data/repository/ReferenceCounterRepository.kt` — atomic `allocateNext` via `DatabaseClient`.
  - `.../modules/auth/usecases/ReferenceNumberService.kt` — compose the formatted number.
- **Create** tests:
  - `src/test/kotlin/com/farmerxential/agri/auth/UserPopulationTest.kt`
  - `src/test/kotlin/com/farmerxential/agri/auth/ReferenceNumberServiceTest.kt`
- **Modify** `.../auth/domain/model/User.kt`, `.../auth/data/entity/UserEntity.kt`, `.../auth/data/repository/UserRepositoryAdapter.kt` — add `referenceNo`.
- **Modify** `.../auth/usecases/RegisterUserUseCase.kt` — allocate + set at creation.
- **Modify** `.../users/dto/response/AdminUserResponse.kt`, `.../users/dto/response/UserDetailResponse.kt` — expose `referenceNo`; and `.../users/domain/usecase/UsersService.kt` where `UserDetailResponse` is built.
- **Modify** tests: `src/test/kotlin/com/farmerxential/agri/auth/RegisterUserUseCaseTest.kt` (stub the new service).

---

### Task 1: V23 migration — `users.reference_no` + `reference_counters` + backfill

**Files:**
- Create: `src/main/resources/db/migration/V23__add_user_reference_no.sql`

**Interfaces:**
- Consumes: `tenants.code` (Plan 1), `user_roles`, `roles`.
- Produces: `users.reference_no TEXT` (unique per tenant), table `reference_counters(tenant_id, population, last_seq)` seeded to the max issued.

- [ ] **Step 1: Write the migration**

Create `src/main/resources/db/migration/V23__add_user_reference_no.sql`:

```sql
-- Memorable per-user reference number "<tenants.code>-<FRM|STF>-<seq>" (e.g. FX-FRM-000123).
-- FRM = farmers, STF = staff (any operator role); guests get none. The numeric part is a
-- per-(tenant, population) sequence held in reference_counters. Backfills existing users in
-- signup order; only fills NULLs, so it is safe to re-run.
ALTER TABLE users ADD COLUMN IF NOT EXISTS reference_no TEXT;

CREATE TABLE IF NOT EXISTS reference_counters (
    tenant_id  UUID        NOT NULL,
    population VARCHAR(16) NOT NULL,   -- 'FARMER' | 'STAFF'
    last_seq   BIGINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (tenant_id, population)
);

WITH classified AS (
    SELECT u.id, u.tenant_id, u.created_at,
        CASE
          WHEN EXISTS (SELECT 1 FROM user_roles ur JOIN roles r ON r.id = ur.role_id
                       WHERE ur.user_id = u.id AND r.name = 'FARMER') THEN 'FARMER'
          WHEN EXISTS (SELECT 1 FROM user_roles ur JOIN roles r ON r.id = ur.role_id
                       WHERE ur.user_id = u.id AND r.name IN
                       ('OFFICE_USER','EXTENSION_WORKER','ADMIN','SUPER_ADMIN','OWNER')) THEN 'STAFF'
          ELSE NULL
        END AS population
    FROM users u
    WHERE u.reference_no IS NULL
),
numbered AS (
    SELECT id, tenant_id, population,
        ROW_NUMBER() OVER (PARTITION BY tenant_id, population
                           ORDER BY created_at, id) AS seq
    FROM classified WHERE population IS NOT NULL
)
UPDATE users u
SET reference_no = t.code || '-'
                   || CASE n.population WHEN 'FARMER' THEN 'FRM' ELSE 'STF' END
                   || '-' || lpad(n.seq::text, 6, '0')
FROM numbered n JOIN tenants t ON t.id = n.tenant_id
WHERE u.id = n.id;

-- Seed counters. Code has no '-', so population+seq are the fixed 2nd/3rd '-' segments.
INSERT INTO reference_counters (tenant_id, population, last_seq)
SELECT tenant_id,
       CASE split_part(reference_no, '-', 2) WHEN 'FRM' THEN 'FARMER' ELSE 'STAFF' END,
       MAX(split_part(reference_no, '-', 3)::bigint)
FROM users WHERE reference_no IS NOT NULL
GROUP BY tenant_id, 2
ON CONFLICT (tenant_id, population) DO UPDATE SET last_seq = EXCLUDED.last_seq;

CREATE UNIQUE INDEX IF NOT EXISTS ux_users_tenant_reference_no
    ON users (tenant_id, reference_no) WHERE reference_no IS NOT NULL;
```

- [ ] **Step 2: Apply and verify against local Postgres**

Run:
```bash
psql "postgresql://postgres:postgres@localhost:5432/agrotech" -v ON_ERROR_STOP=1 \
  -f src/main/resources/db/migration/V23__add_user_reference_no.sql
psql "postgresql://postgres:postgres@localhost:5432/agrotech" -c \
  "SELECT reference_no FROM users WHERE reference_no IS NOT NULL ORDER BY reference_no LIMIT 10;"
psql "postgresql://postgres:postgres@localhost:5432/agrotech" -c \
  "SELECT tenant_id, population, last_seq FROM reference_counters ORDER BY population;"
```
Expected: no SQL errors; reference numbers look like `FX-FRM-000001`, `FX-STF-000001`; each counter's `last_seq` equals the count of that population in that tenant. (If Postgres isn't running, confirm the app boots with Flyway applying V23.)

- [ ] **Step 3: Commit**

```bash
git add src/main/resources/db/migration/V23__add_user_reference_no.sql
git commit -m "feat(users): V23 add reference_no + reference_counters + backfill

Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>"
```

---

### Task 2: `UserPopulation` — role → population + prefix

Pure derivation, so it can be unit-tested and shared by the service (and it documents the same rule the migration hardcodes).

**Files:**
- Create: `src/main/kotlin/com/farmerxential/agri/modules/auth/domain/model/UserPopulation.kt`
- Test: `src/test/kotlin/com/farmerxential/agri/auth/UserPopulationTest.kt`

**Interfaces:**
- Consumes: `RoleEnum` names (plain strings).
- Produces:
  - `enum class UserPopulation(val prefix: String) { FARMER("FRM"), STAFF("STF") }`
  - `fun UserPopulation.Companion.fromRoles(roleNames: Collection<String>): UserPopulation?`

- [ ] **Step 1: Write the failing test**

Create `src/test/kotlin/com/farmerxential/agri/auth/UserPopulationTest.kt`:

```kotlin
package com.farmerxential.agri.auth

import com.farmerxential.agri.modules.auth.domain.model.UserPopulation
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class UserPopulationTest {

    @Test
    fun `farmer role maps to FARMER regardless of other roles`() {
        assertEquals(UserPopulation.FARMER, UserPopulation.fromRoles(listOf("FARMER")))
        assertEquals(UserPopulation.FARMER, UserPopulation.fromRoles(listOf("FARMER", "ADMIN")))
    }

    @Test
    fun `any staff role maps to STAFF`() {
        assertEquals(UserPopulation.STAFF, UserPopulation.fromRoles(listOf("EXTENSION_WORKER")))
        assertEquals(UserPopulation.STAFF, UserPopulation.fromRoles(listOf("OFFICE_USER")))
        assertEquals(UserPopulation.STAFF, UserPopulation.fromRoles(listOf("ADMIN")))
        assertEquals(UserPopulation.STAFF, UserPopulation.fromRoles(listOf("OWNER")))
    }

    @Test
    fun `guest-only or empty maps to null`() {
        assertNull(UserPopulation.fromRoles(listOf("GUEST")))
        assertNull(UserPopulation.fromRoles(emptyList()))
    }

    @Test
    fun `derivation is case-insensitive`() {
        assertEquals(UserPopulation.FARMER, UserPopulation.fromRoles(listOf("farmer")))
        assertEquals(UserPopulation.STAFF, UserPopulation.fromRoles(listOf("admin")))
    }

    @Test
    fun `prefixes are FRM and STF`() {
        assertEquals("FRM", UserPopulation.FARMER.prefix)
        assertEquals("STF", UserPopulation.STAFF.prefix)
    }
}
```

- [ ] **Step 2: Run to verify it fails**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain compileTestKotlin`
Expected: FAIL — `UserPopulation` unresolved.

- [ ] **Step 3: Write the enum**

Create `src/main/kotlin/com/farmerxential/agri/modules/auth/domain/model/UserPopulation.kt`:

```kotlin
package com.farmerxential.agri.modules.auth.domain.model

/**
 * The two stable populations a reference number distinguishes: farmers (end-users) and staff (any
 * operator role). A user's specific role can change, but the population is fixed at creation — so the
 * prefix encodes an immutable fact, not the mutable exact role. Mirrors the V23 backfill's CASE.
 */
enum class UserPopulation(val prefix: String) {
    FARMER("FRM"),
    STAFF("STF");

    companion object {
        private val STAFF_ROLES = setOf("OFFICE_USER", "EXTENSION_WORKER", "ADMIN", "SUPER_ADMIN", "OWNER")

        /** FARMER dominates; else any staff role -> STAFF; else null (guest-only / none). */
        fun fromRoles(roleNames: Collection<String>): UserPopulation? {
            val upper = roleNames.map { it.uppercase() }.toSet()
            return when {
                "FARMER" in upper -> FARMER
                upper.any { it in STAFF_ROLES } -> STAFF
                else -> null
            }
        }
    }
}
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain test --tests "com.farmerxential.agri.auth.UserPopulationTest"`
Expected: PASS (5 tests).

- [ ] **Step 5: Commit**

```bash
git add src/main/kotlin/com/farmerxential/agri/modules/auth/domain/model/UserPopulation.kt \
        src/test/kotlin/com/farmerxential/agri/auth/UserPopulationTest.kt
git commit -m "feat(users): population derivation (FARMER/STAFF -> FRM/STF)

Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>"
```

---

### Task 3: `ReferenceCounterRepository` — atomic per-(tenant, population) allocation

Uses `DatabaseClient` directly (the counter table has a composite key, awkward for `CoroutineCrudRepository`). The upsert-returning statement is atomic under concurrency.

**Files:**
- Create: `src/main/kotlin/com/farmerxential/agri/modules/auth/data/repository/ReferenceCounterRepository.kt`

**Interfaces:**
- Consumes: `reference_counters` table (Task 1); Spring `DatabaseClient` bean.
- Produces: `suspend fun ReferenceCounterRepository.allocateNext(tenantId: UUID, population: String): Long`.

- [ ] **Step 1: Write the repository**

Create `src/main/kotlin/com/farmerxential/agri/modules/auth/data/repository/ReferenceCounterRepository.kt`:

```kotlin
package com.farmerxential.agri.modules.auth.data.repository

import kotlinx.coroutines.reactor.awaitSingle
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Repository
import java.util.UUID

/**
 * Allocates the next per-(tenant, population) sequence with a single atomic upsert-returning
 * statement. The ON CONFLICT DO UPDATE takes a row lock, so concurrent registrations in the same
 * tenant/population get distinct numbers; the row is created on first use.
 */
@Repository
class ReferenceCounterRepository(
    private val client: DatabaseClient
) {
    suspend fun allocateNext(tenantId: UUID, population: String): Long =
        client.sql(
            """
            INSERT INTO reference_counters (tenant_id, population, last_seq)
            VALUES (:tenantId, :population, 1)
            ON CONFLICT (tenant_id, population)
            DO UPDATE SET last_seq = reference_counters.last_seq + 1
            RETURNING last_seq
            """.trimIndent()
        )
            .bind("tenantId", tenantId)
            .bind("population", population)
            .map { row -> (row.get("last_seq", java.lang.Long::class.java) as java.lang.Long).toLong() }
            .one()
            .awaitSingle()
}
```

- [ ] **Step 2: Compile**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain compileKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Smoke-test the atomic query against local Postgres**

Run:
```bash
psql "postgresql://postgres:postgres@localhost:5432/agrotech" -c \
"INSERT INTO reference_counters (tenant_id, population, last_seq)
 VALUES ('00000000-0000-0000-0000-000000000000','SMOKE',1)
 ON CONFLICT (tenant_id, population) DO UPDATE SET last_seq = reference_counters.last_seq + 1
 RETURNING last_seq;"
# run it a second time -> should return 2
psql "postgresql://postgres:postgres@localhost:5432/agrotech" -c \
"INSERT INTO reference_counters (tenant_id, population, last_seq)
 VALUES ('00000000-0000-0000-0000-000000000000','SMOKE',1)
 ON CONFLICT (tenant_id, population) DO UPDATE SET last_seq = reference_counters.last_seq + 1
 RETURNING last_seq;"
# cleanup
psql "postgresql://postgres:postgres@localhost:5432/agrotech" -c \
"DELETE FROM reference_counters WHERE population='SMOKE';"
```
Expected: first returns `1`, second returns `2`.

- [ ] **Step 4: Commit**

```bash
git add src/main/kotlin/com/farmerxential/agri/modules/auth/data/repository/ReferenceCounterRepository.kt
git commit -m "feat(users): atomic reference-counter allocation

Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>"
```

---

### Task 4: `ReferenceNumberService` — compose the formatted number

Derives population, looks up the tenant `code`, allocates the sequence, formats. Returns `null` for guests. TDD with mocked counter + tenant repositories.

**Files:**
- Create: `src/main/kotlin/com/farmerxential/agri/modules/auth/usecases/ReferenceNumberService.kt`
- Test: `src/test/kotlin/com/farmerxential/agri/auth/ReferenceNumberServiceTest.kt`

**Interfaces:**
- Consumes (Tasks 2, 3, Plan 1): `UserPopulation.fromRoles`, `ReferenceCounterRepository.allocateNext`, `TenantRepositoryPort.findById(id).code`.
- Produces: `suspend fun ReferenceNumberService.generate(tenantId: UUID, roleNames: Collection<String>): String?`

- [ ] **Step 1: Write the failing test**

Create `src/test/kotlin/com/farmerxential/agri/auth/ReferenceNumberServiceTest.kt`:

```kotlin
package com.farmerxential.agri.auth

import com.farmerxential.agri.modules.auth.data.repository.ReferenceCounterRepository
import com.farmerxential.agri.modules.auth.usecases.ReferenceNumberService
import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import com.farmerxential.agri.modules.tenant.domain.port.TenantRepositoryPort
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID

class ReferenceNumberServiceTest {

    private lateinit var counters: ReferenceCounterRepository
    private lateinit var tenants: TenantRepositoryPort
    private lateinit var service: ReferenceNumberService
    private val tenantId = UUID.randomUUID()

    @BeforeEach
    fun setUp() {
        counters = mockk()
        tenants = mockk()
        service = ReferenceNumberService(counters, tenants)
        coEvery { tenants.findById(tenantId) } returns
            Tenant(id = tenantId, name = "Farmerxential", slug = "farmerxential-org", code = "FX")
    }

    @Test
    fun `formats a farmer number as CODE-FRM-6digit`() = runTest {
        coEvery { counters.allocateNext(tenantId, "FARMER") } returns 123
        assertEquals("FX-FRM-000123", service.generate(tenantId, listOf("FARMER")))
    }

    @Test
    fun `formats a staff number as CODE-STF-6digit`() = runTest {
        coEvery { counters.allocateNext(tenantId, "STAFF") } returns 45
        assertEquals("FX-STF-000045", service.generate(tenantId, listOf("EXTENSION_WORKER")))
    }

    @Test
    fun `guest-only user gets no number and allocates nothing`() = runTest {
        assertNull(service.generate(tenantId, listOf("GUEST")))
    }

    @Test
    fun `sequence beyond 6 digits is not truncated`() = runTest {
        coEvery { counters.allocateNext(tenantId, "FARMER") } returns 1234567
        assertEquals("FX-FRM-1234567", service.generate(tenantId, listOf("FARMER")))
    }
}
```

- [ ] **Step 2: Run to verify it fails**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain compileTestKotlin`
Expected: FAIL — `ReferenceNumberService` unresolved.

- [ ] **Step 3: Write the service**

Create `src/main/kotlin/com/farmerxential/agri/modules/auth/usecases/ReferenceNumberService.kt`:

```kotlin
package com.farmerxential.agri.modules.auth.usecases

import com.farmerxential.agri.modules.auth.data.repository.ReferenceCounterRepository
import com.farmerxential.agri.modules.auth.domain.model.UserPopulation
import com.farmerxential.agri.modules.tenant.domain.port.TenantRepositoryPort
import org.springframework.stereotype.Service
import java.util.UUID

/**
 * Turns (tenant, roles) into a memorable reference number "<tenants.code>-<FRM|STF>-<seq>", or null
 * for guests. Called inside the registration transaction so the counter allocation commits/rolls back
 * with the user insert.
 */
@Service
class ReferenceNumberService(
    private val counters: ReferenceCounterRepository,
    private val tenants: TenantRepositoryPort
) {
    suspend fun generate(tenantId: UUID, roleNames: Collection<String>): String? {
        val population = UserPopulation.fromRoles(roleNames) ?: return null
        val code = tenants.findById(tenantId)?.code ?: return null
        val seq = counters.allocateNext(tenantId, population.name)
        return "$code-${population.prefix}-${seq.toString().padStart(6, '0')}"
    }
}
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain test --tests "com.farmerxential.agri.auth.ReferenceNumberServiceTest"`
Expected: PASS (4 tests).

- [ ] **Step 5: Commit**

```bash
git add src/main/kotlin/com/farmerxential/agri/modules/auth/usecases/ReferenceNumberService.kt \
        src/test/kotlin/com/farmerxential/agri/auth/ReferenceNumberServiceTest.kt
git commit -m "feat(users): ReferenceNumberService composes CODE-PREFIX-SEQ

Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>"
```

---

### Task 5: Add `referenceNo` to the User model, entity, and adapter mapping

Carries the column through the domain so every `User`-returning path (getUserById, /auth/register) exposes it, and so `updateUser`'s `user.copy(...)` preserves it (immutability by preservation).

**Files:**
- Modify: `.../auth/domain/model/User.kt`
- Modify: `.../auth/data/entity/UserEntity.kt`
- Modify: `.../auth/data/repository/UserRepositoryAdapter.kt`

**Interfaces:**
- Produces: `User.referenceNo: String?`, `UserEntity.referenceNo: String?` (column `reference_no`).

- [ ] **Step 1: Add the field to the domain model**

In `.../auth/domain/model/User.kt`, add after `profilePicture`:

```kotlin
    val referenceNo: String? = null,
```

- [ ] **Step 2: Add the column to the entity**

In `.../auth/data/entity/UserEntity.kt`, add after the `profile_picture` column:

```kotlin
    @Column("reference_no")
    val referenceNo: String? = null,
```

- [ ] **Step 3: Map it in both directions in the adapter**

In `.../auth/data/repository/UserRepositoryAdapter.kt`, add `referenceNo = referenceNo,` to BOTH `toDomain()` and `toEntity()` (place it next to `profilePicture = profilePicture,`).

- [ ] **Step 4: Compile**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain compileKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Commit**

```bash
git add src/main/kotlin/com/farmerxential/agri/modules/auth/domain/model/User.kt \
        src/main/kotlin/com/farmerxential/agri/modules/auth/data/entity/UserEntity.kt \
        src/main/kotlin/com/farmerxential/agri/modules/auth/data/repository/UserRepositoryAdapter.kt
git commit -m "feat(users): carry referenceNo through user model/entity/adapter

Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>"
```

---

### Task 6: Assign `referenceNo` at registration

Wire the service into `RegisterUserUseCase.execute`: compute the effective roles, generate the number, and include it in the `User(...)` that gets saved — all inside the existing `@Transactional`.

**Files:**
- Modify: `.../auth/usecases/RegisterUserUseCase.kt`
- Test: `src/test/kotlin/com/farmerxential/agri/auth/RegisterUserUseCaseTest.kt`

**Interfaces:**
- Consumes (Task 4): `ReferenceNumberService.generate(tenantId, roleNames)`.

- [ ] **Step 1: Update the test to stub the new dependency and assert the number is set**

In `src/test/kotlin/com/farmerxential/agri/auth/RegisterUserUseCaseTest.kt`:

Add a mock field and construct it. After the existing `mediaService`/`eventPublisher` mock setup, add:
```kotlin
        referenceNumberService = mockk()
        coEvery { referenceNumberService.generate(any(), any()) } returns "FX-FRM-000001"
```
Declare the field with the others:
```kotlin
    private lateinit var referenceNumberService: com.farmerxential.agri.modules.auth.usecases.ReferenceNumberService
```
And pass it to the `RegisterUserUseCase(...)` constructor in the position matching Step 3 (immediately after `eventPublisher`, before `jacksonObjectMapper()`).

Then add a test:
```kotlin
    @Test
    fun `execute assigns the generated reference number to the saved user`() = runTest {
        val userId = UUID.randomUUID()
        val slot = io.mockk.slot<com.farmerxential.agri.modules.auth.domain.model.User>()
        coEvery { userRepository.save(capture(slot)) } answers {
            slot.captured.copy(id = userId)
        }
        coEvery { roleRepository.findByName(any()) } returns null   // skip role/profile side-effects

        useCase.execute(
            RegisterUserRequest<Unit>(
                firstName = "Jane", lastName = "Doe", email = "jane3@example.com",
                phone = "555", password = "pw", roles = listOf(RoleEnum.FARMER.name)
            ),
            tenantIdHeader
        )

        assertEquals("FX-FRM-000001", slot.captured.referenceNo)
    }
```
(Import `RoleEnum` and `assertEquals` are already present in the file.)

- [ ] **Step 2: Run to verify it fails**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain compileTestKotlin`
Expected: FAIL — `referenceNumberService` unresolved / `RegisterUserUseCase` constructor arity mismatch / `referenceNo` unresolved on captured user (until Task 5 merged — it is).

- [ ] **Step 3: Inject the service and set the number**

In `.../auth/usecases/RegisterUserUseCase.kt`, add the constructor parameter after `eventPublisher`:
```kotlin
    private val referenceNumberService: ReferenceNumberService,
```
(Same package, no import needed.)

Then change the head of `execute` so roles are known before the save, generate the number, and include it. Replace:
```kotlin
        val newUser = userRepository.save(
            User(
                tenantId = tenantUuid,
                firstName = request.firstName,
                lastName = request.lastName,
                email = request.email.lowercase(),
                phone = request.phone,
                address = request.address,
                state = request.state,
                lga = request.lga,
                profilePicture = request.profilePicture,
                passwordHash = passwordEncoder.encode(request.password),
                createdBy = createdByUuid
            )
        )
        val userId = newUser.id!!
        // Adopt the staged user-level profile-picture upload (no-op for a blank value / legacy URL).
        mediaService.promote(request.profilePicture)

        val roles = request.roles.ifEmpty { listOf(RoleEnum.FARMER.name) }
```
with:
```kotlin
        val roles = request.roles.ifEmpty { listOf(RoleEnum.FARMER.name) }
        // Memorable per-user reference number, allocated inside this transaction (null for guests).
        val referenceNo = referenceNumberService.generate(tenantUuid, roles)
        val newUser = userRepository.save(
            User(
                tenantId = tenantUuid,
                firstName = request.firstName,
                lastName = request.lastName,
                email = request.email.lowercase(),
                phone = request.phone,
                address = request.address,
                state = request.state,
                lga = request.lga,
                profilePicture = request.profilePicture,
                referenceNo = referenceNo,
                passwordHash = passwordEncoder.encode(request.password),
                createdBy = createdByUuid
            )
        )
        val userId = newUser.id!!
        // Adopt the staged user-level profile-picture upload (no-op for a blank value / legacy URL).
        mediaService.promote(request.profilePicture)
```
(The later `roles.forEach { ... }` and `request.userProfile?.let { ... roles.forEach ... }` now reuse this earlier `roles` val — delete the old duplicate `val roles = request.roles.ifEmpty { ... }` line that used to sit below `mediaService.promote`.)

- [ ] **Step 4: Run the registration tests**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain test --tests "com.farmerxential.agri.auth.RegisterUserUseCaseTest"`
Expected: PASS (existing tests + the new one).

- [ ] **Step 5: Commit**

```bash
git add src/main/kotlin/com/farmerxential/agri/modules/auth/usecases/RegisterUserUseCase.kt \
        src/test/kotlin/com/farmerxential/agri/auth/RegisterUserUseCaseTest.kt
git commit -m "feat(users): assign reference number at registration

Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>"
```

---

### Task 7: Expose `referenceNo` on the directory + detail responses

**Files:**
- Modify: `.../users/dto/response/AdminUserResponse.kt`
- Modify: `.../users/dto/response/UserDetailResponse.kt`
- Modify: `.../users/domain/usecase/UsersService.kt` (the `UserDetailResponse(...)` builder in `getUserDetail`)

**Interfaces:**
- Consumes (Task 5): `User.referenceNo`.
- Produces: `AdminUserResponse.referenceNo`, `UserDetailResponse.referenceNo`.

- [ ] **Step 1: Add to `AdminUserResponse` (field + mapper)**

In `.../users/dto/response/AdminUserResponse.kt`, add `val referenceNo: String?,` to the data class (after `profilePicture`), add the same parameter to the `from(...)` companion signature is not needed — map directly from `user`. In the `from(...)` body add `referenceNo = user.referenceNo,` alongside `profilePicture = user.profilePicture,`.

- [ ] **Step 2: Add to `UserDetailResponse` (field + builder)**

In `.../users/dto/response/UserDetailResponse.kt`, add `val referenceNo: String?,` after `profilePicture`.

In `.../users/domain/usecase/UsersService.kt`, in `getUserDetail`'s `return UserDetailResponse(...)`, add `referenceNo = user.referenceNo,` next to `profilePicture = user.profilePicture,`.

- [ ] **Step 3: Compile**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain compileKotlin`
Expected: BUILD SUCCESSFUL. (If any other caller constructs `AdminUserResponse(...)`/`UserDetailResponse(...)` positionally, fix it — compile surfaces it.)

- [ ] **Step 4: Run the full suite**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain test`
Expected: BUILD SUCCESSFUL, no regressions.

- [ ] **Step 5: Commit**

```bash
git add src/main/kotlin/com/farmerxential/agri/modules/users
git commit -m "feat(users): expose referenceNo on directory + detail responses

Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>"
```

---

### Task 8: Expose `referenceNo` on `/auth/me` (update the Postgres function)

**Files:**
- Create: `src/main/resources/db/migration/V24__reference_no_in_current_user_profile.sql`
- Modify: `.../auth/dto/CurrentUserProjection.kt`
- Modify: `.../auth/dto/response/CurrentUserResponse.kt`
- Modify: `.../auth/usecases/GetCurrentUserUseCase.kt`

**Interfaces:**
- Consumes (Task 5): `users.reference_no`.
- Produces: `CurrentUserResponse.referenceNo`, `CurrentUserProjection.referenceNo`.

- [ ] **Step 1: Write the migration (DROP + CREATE with the new column)**

Create `src/main/resources/db/migration/V24__reference_no_in_current_user_profile.sql`. Reproduce the V6 body verbatim, adding `reference_no text` to `RETURNS TABLE` (after `status`) and `u.reference_no` to the SELECT (after `u.status`):

```sql
-- Add the user's reference_no to GET /auth/me. The RETURNS TABLE signature changes, so the
-- function must be dropped and recreated (CREATE OR REPLACE cannot change output columns). Body is
-- V6 verbatim plus the new scalar column.
DROP FUNCTION IF EXISTS public.get_current_user_profile(uuid);

CREATE FUNCTION public.get_current_user_profile(p_user_id uuid)
RETURNS TABLE (
    user_id uuid,
    email text,
    first_name text,
    last_name text,
    phone text,
    status text,
    reference_no text,
    tenant jsonb,
    roles jsonb,
    extension_worker jsonb,
    farmer jsonb,
    office_profile jsonb
)
LANGUAGE 'sql'
STABLE
AS $BODY$
SELECT
    u.id,
    u.email,
    u.first_name,
    u.last_name,
    u.phone,
    u.status,
    u.reference_no,
    (
        SELECT jsonb_build_object('id', t.id, 'name', t.name, 'slug', t.slug, 'status', t.status, 'type', t.type)
        FROM tenants t WHERE t.id = u.tenant_id
    ) AS tenant,
    (
        SELECT COALESCE(jsonb_agg(role_data), '[]'::jsonb)
        FROM (
            SELECT jsonb_build_object(
                'id', r.id,
                'name', r.name,
                'description', r.description,
                'permissions', (
                    SELECT COALESCE(jsonb_agg(jsonb_build_object('id', p.id, 'name', p.name, 'description', p.description)), '[]'::jsonb)
                    FROM role_permissions rp
                    INNER JOIN permissions p ON p.id = rp.permission_id
                    WHERE rp.role_id = r.id
                )
            ) AS role_data
            FROM roles r
            INNER JOIN user_roles ur ON ur.role_id = r.id
            WHERE ur.user_id = u.id
        ) roles_sub
    ) AS roles,
    (
        SELECT jsonb_build_object(
            'regionId', ewp.region_id,
            'activeCases', ewp.active_cases,
            'region', (
                SELECT jsonb_build_object('id', reg.id, 'name', reg.name, 'district', reg.district)
                FROM regions reg WHERE reg.id = ewp.region_id
            ),
            'specialties', (
                SELECT COALESCE(jsonb_agg(jsonb_build_object('id', s.id, 'name', s.name, 'description', s.description)), '[]'::jsonb)
                FROM extension_worker_specialties ews
                INNER JOIN specialties s ON s.id = ews.specialty_id
                WHERE ews.worker_id = ewp.id
            )
        )
        FROM extension_worker_profiles ewp WHERE ewp.user_id = u.id AND ewp.tenant_id = u.tenant_id
    ) AS extension_worker,
    (
        SELECT jsonb_build_object(
            'verificationStatus', fp.verification_status,
            'vulnerabilityScore', fp.vulnerability_score,
            'regionId', fp.region_id,
            'region', (
                SELECT jsonb_build_object('id', reg.id, 'name', reg.name, 'district', reg.district)
                FROM regions reg WHERE reg.id = fp.region_id
            )
        )
        FROM farmer_profiles fp WHERE fp.user_id = u.id AND fp.tenant_id = u.tenant_id
    ) AS farmer,
    (
        SELECT jsonb_build_object(
            'employeeCode', op.employee_code,
            'jobTitle', op.job_title,
            'department', op.department,
            'designation', op.designation
        )
        FROM office_user_profiles op WHERE op.user_id = u.id AND op.tenant_id = u.tenant_id
    ) AS office_profile
FROM users u
WHERE u.id = p_user_id;
$BODY$;
```

- [ ] **Step 2: Apply and verify against local Postgres**

Run:
```bash
psql "postgresql://postgres:postgres@localhost:5432/agrotech" -v ON_ERROR_STOP=1 \
  -f src/main/resources/db/migration/V24__reference_no_in_current_user_profile.sql
psql "postgresql://postgres:postgres@localhost:5432/agrotech" -c \
  "SELECT user_id, reference_no FROM get_current_user_profile(
     (SELECT id FROM users WHERE reference_no IS NOT NULL LIMIT 1));"
```
Expected: no errors; the row includes a `reference_no`.

- [ ] **Step 3: Add `referenceNo` to the projection**

In `.../auth/dto/CurrentUserProjection.kt`, add after `status`:
```kotlin
    val referenceNo: String?,
```

- [ ] **Step 4: Add `referenceNo` to the response and map it**

In `.../auth/dto/response/CurrentUserResponse.kt`, add `val referenceNo: String?,` to `CurrentUserResponse` (after `status`).

In `.../auth/usecases/GetCurrentUserUseCase.kt`, add to the `CurrentUserResponse(...)` builder after `status = row.status,`:
```kotlin
            referenceNo = row.referenceNo,
```

- [ ] **Step 5: Compile and run the full suite**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain test`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add src/main/resources/db/migration/V24__reference_no_in_current_user_profile.sql \
        src/main/kotlin/com/farmerxential/agri/modules/auth/dto/CurrentUserProjection.kt \
        src/main/kotlin/com/farmerxential/agri/modules/auth/dto/response/CurrentUserResponse.kt \
        src/main/kotlin/com/farmerxential/agri/modules/auth/usecases/GetCurrentUserUseCase.kt
git commit -m "feat(users): expose referenceNo on /auth/me

Co-Authored-By: Claude Opus 4.8 <noreply@anthropic.com>"
```

---

## Done criteria

- `users.reference_no` exists (unique per tenant) and every non-guest existing user has a backfilled `CODE-PREFIX-SEQ` number; `reference_counters` seeded.
- New registrations get a number allocated atomically inside the transaction: farmers `…-FRM-…`, staff `…-STF-…`, guests `null`.
- The number is immutable — no update path writes it (`updateUser`'s `copy` preserves it).
- `referenceNo` is returned on `/users`, `/users/{id}`, `/users/{id}/detail`, `POST /auth/register`, and `GET /auth/me`.
- Full test suite green.
