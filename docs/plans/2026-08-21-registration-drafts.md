# Farmer Registration Drafts Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let a staff member stop part-way through registering a farmer, and resume later with everything — including uploaded photos — intact.

**Architecture:** One table, `registration_drafts`, holding the form as opaque `jsonb`, keyed to `(tenant_id, created_by)`, autosaved with a compare-and-set on `version`. Nothing else in the system reads the payload. Submit reuses the existing create-user endpoint with a `draftId`, deleting the draft inside the registration transaction. Uploaded photos survive the 24h staging sweep via a `retain_until` instant on the media row, refreshed on every draft save.

**Tech Stack:** Kotlin 2.0, Spring WebFlux + coroutines, R2DBC/Postgres, Flyway, JUnit 5 + MockK, `WebTestClient`.

**Spec:** `docs/plans/2026-08-21-registration-drafts-design.md`

## Global Constraints

- **Do not commit.** Every task ends at a green test run. The user stages and commits their own history. (This replaces the "Commit" step the writing-plans skill's template normally ends each task with.)
- **Module location:** all new code lives under `app/src/main/kotlin/com/farmerxential/agri/modules/users/drafts/`. A top-level `drafts` module would add a `users -> drafts` edge that `ArchitectureRulesTest` rejects until baselined.
- **One type per file, named after it.** `ArchitectureRulesTest` rule 6 fails the build otherwise — no bundled DTO files.
- **`domain/` must not import `data/`.** Rule 3. Services depend on the port; only the adapter sees the entity.
- **Timestamps:** new columns are `TIMESTAMPTZ` ↔ `OffsetDateTime` (the `V39` convention). The one exception is `uploaded_media.retain_until`, which must be `TIMESTAMP` ↔ `LocalDateTime` to match that table's existing columns.
- **Draft lifetime:** 30 days from last edit. **Payload cap:** 256 KB. **Autosave debounce (frontend):** 2s.
- **Authorization:** `Authz.FARMERS_CREATE` on every draft endpoint.
- **Build command:** `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain` — this repo has no `gradlew`.
- **Migration tests need PostgreSQL 17.** The local `docker compose` Postgres is `postgis:16-3.4-alpine`, and the baseline fixture was dumped from prod's PG17, so it fails on `SET transaction_timeout` — a PG17 setting. This is pre-existing and affects `ActivityLogSchemaTest` equally. Run a throwaway 17 alongside and point the documented override at it:

  ```bash
  docker run -d --name agri-pg17-test -e POSTGRES_PASSWORD=postgrespassword -p 5433:5432 postgres:17-alpine
  export MIGRATION_TEST_JDBC_URL=jdbc:postgresql://localhost:5433/postgres
  ```

  Without it the migration tests **skip** rather than fail, and a task can look green while asserting nothing.

### Scope added during execution: idempotency keys on registration

Requested after Task 5. The frontend generates a key per registration attempt and sends it as an
`Idempotency-Key` header on `POST /admin-dashboard/users`; the server stores it and, on a replay,
returns the farmer the first attempt created instead of creating a second one.

This does **not** replace the draft-spend guard from the spec — the two cover different failures and
are layered, idempotency checked first:

| Failure | Caught by | Result |
|---|---|---|
| Lost response, client retries the same request | idempotency key | The original farmer, 200 |
| Double-click, two requests in flight | idempotency key (`ON CONFLICT DO NOTHING` serialises them) | 409 while the first is still running |
| Resubmitting an already-finished draft from a stale tab | draft-spend | 409 "already submitted" |
| Same key reused for a *different* farmer | request hash | 409 — otherwise it silently returns the wrong person |

Design decisions, and why:

- **The claim lives inside `RegisterUserUseCase`'s existing `@Transactional` block.** A rollback then
  releases the key, so a registration that failed is retryable with the same key. Claiming in a
  separate committed transaction would burn the key permanently on any error, and the operator would
  have to invent a new one to retry — which is exactly what an idempotency key exists to avoid.
- **`INSERT … ON CONFLICT DO NOTHING`, not catch-the-unique-violation.** In Postgres a unique
  violation aborts the surrounding transaction, so the replay path could not then read the stored
  result. Row count of 0 means "someone already claimed this" without poisoning the transaction —
  the pattern `NotificationR2dbcRepository.insertIfAbsent` already uses in this codebase.
- **Store `result_user_id`, not the response body.** The farmer is re-read by id on replay. A stored
  JSON response is a second copy of something that can change, and it would go stale the moment the
  user record is edited.
- **24-hour lifetime**, purged by the Task 7 job.

### Deliberate change from the spec

The spec gives `registration_drafts` a `media_keys TEXT[]` column. **Drop it.** Once `retain_until` lives on the media row, the extracted keys are needed only in the instant of the save that calls `retain(...)` — nothing ever reads them back. Persisting them would add a Postgres array mapping this codebase has no precedent for, to store a value with no reader. Extraction still happens exactly as specified; the result just isn't stored.

---

### Task 1: Migration and schema test

**Files:**
- Create: `app/src/main/resources/db/migration/V45__registration_drafts.sql`
- Test: `app/src/test/kotlin/com/farmerxential/agri/migration/RegistrationDraftSchemaTest.kt`

**Interfaces:**
- Consumes: nothing.
- Produces: table `registration_drafts (id, tenant_id, created_by, payload, current_step, version, created_at, updated_at, expires_at)`; column `uploaded_media.retain_until TIMESTAMP NULL`.

- [x] **Step 1: Write the failing test**

Create `app/src/test/kotlin/com/farmerxential/agri/migration/RegistrationDraftSchemaTest.kt`:

```kotlin
package com.farmerxential.agri.migration

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * The isolation guarantee, asserted rather than assumed. A policy that exists but does not bite is
 * indistinguishable from no policy at all until a tenant sees another tenant's half-entered farmer.
 */
class RegistrationDraftSchemaTest {

    @Test
    fun `the table exists with row level security enabled and forced`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val row = connection.createStatement().executeQuery(
                """
                SELECT relrowsecurity, relforcerowsecurity
                  FROM pg_class WHERE relname = 'registration_drafts'
                """
            ).use { it.next(); it.getBoolean(1) to it.getBoolean(2) }

            assertThat(row).isEqualTo(true to true)
        }
    }

    @Test
    fun `uploaded_media carries a nullable retain_until`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val result = connection.createStatement().executeQuery(
                """
                SELECT data_type, is_nullable FROM information_schema.columns
                 WHERE table_name = 'uploaded_media' AND column_name = 'retain_until'
                """
            ).use { if (it.next()) it.getString(1) to it.getString(2) else null }

            assertThat(result).isEqualTo("timestamp without time zone" to "YES")
        }
    }

    @Test
    fun `a draft is invisible to another tenant`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            // SET ROLE agri_app is load-bearing, not tidiness. The test connects as the migration
            // user, which is normally a SUPERUSER, and a superuser bypasses every policy
            // unconditionally — the exact trap V31 was written to close. Without this line the
            // assertion below reads 1 row and the test fails while the policy is perfectly correct.
            // Becoming the non-superuser application role is what puts the policy in the path.
            connection.createStatement().execute("SET ROLE agri_app")
            try {
                connection.createStatement().execute(
                    "SELECT set_config('app.tenant_id', '11111111-1111-1111-1111-111111111111', false)"
                )
                connection.createStatement().execute(
                    """
                    INSERT INTO registration_drafts (id, tenant_id, created_by, payload, expires_at)
                    VALUES (gen_random_uuid(), '11111111-1111-1111-1111-111111111111',
                            '22222222-2222-2222-2222-222222222222', '{}'::jsonb, now() + interval '30 days')
                    """
                )
                connection.createStatement().execute(
                    "SELECT set_config('app.tenant_id', '33333333-3333-3333-3333-333333333333', false)"
                )
                val visible = connection.createStatement()
                    .executeQuery("SELECT count(*) FROM registration_drafts")
                    .use { it.next(); it.getInt(1) }

                assertThat(visible).isZero()
            } finally {
                connection.createStatement().execute("RESET ROLE")
            }
        }
    }
}
```

- [x] **Step 2: Run it and watch it fail**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*RegistrationDraftSchemaTest'`

Expected: FAIL — `relation "registration_drafts" does not exist`. If instead every test **skips**, no Postgres is reachable: `docker compose up -d postgres` first, or the task proves nothing (see `MigrationTestSupport`'s own note on this).

- [x] **Step 3: Write the migration**

Create `app/src/main/resources/db/migration/V45__registration_drafts.sql`:

```sql
-- An unfinished farmer registration, held as the form's own JSON rather than as half-filled rows in
-- users/farmer_profiles/farms. Those tables have NOT NULLs and per-tenant unique indexes on email
-- and phone: a draft living there would have to defeat both, and would block the real registration
-- of an address someone merely typed. Every read over those tables would also need
-- `WHERE status <> 'DRAFT'` added, for ever, and one miss puts a phantom farmer in a dashboard
-- count or the prediction queue.
--
-- The payload is opaque on purpose. Nothing but the client that wrote it ever interprets it, so it
-- is not modelled, not validated and not queried — the form can change shape without a migration.
CREATE TABLE IF NOT EXISTS registration_drafts (
    id           UUID PRIMARY KEY,
    tenant_id    UUID        NOT NULL,
    created_by   UUID        NOT NULL,
    payload      JSONB       NOT NULL DEFAULT '{}'::jsonb,
    -- INT rather than SMALLINT. Postgres hands a smallint back as a Short, and this codebase matches
    -- that exactly where it uses one (NotificationOutboxEntity.attempts) — which would put a Short in
    -- the entity, the port, the service, the DTO and the controller to save two bytes on a table
    -- holding a few hundred rows.
    current_step INT         NOT NULL DEFAULT 0,
    -- Compare-and-set target. Two tabs on one draft is a real case (open the form, open the farmer
    -- list in another tab, come back), and last-write-wins without detection loses the work this
    -- feature exists to keep.
    version      INT         NOT NULL DEFAULT 1,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at   TIMESTAMPTZ NOT NULL
);

-- The list query: this user's drafts in this tenant, newest first.
CREATE INDEX IF NOT EXISTS idx_registration_drafts_owner
    ON registration_drafts (tenant_id, created_by, updated_at DESC);

-- The nightly purge.
CREATE INDEX IF NOT EXISTS idx_registration_drafts_expiry
    ON registration_drafts (expires_at);

-- Same shape as every policy in V36. The platform-scope branch has exactly one caller: the purge,
-- whose whole job is to scan every tenant.
ALTER TABLE registration_drafts ENABLE ROW LEVEL SECURITY;
ALTER TABLE registration_drafts FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS registration_drafts_tenant_isolation ON registration_drafts;
CREATE POLICY registration_drafts_tenant_isolation ON registration_drafts
    USING (tenant_id = app_current_tenant() OR app_platform_scope())
    WITH CHECK (tenant_id = app_current_tenant() OR app_platform_scope());

-- Granted explicitly, even though V31's ALTER DEFAULT PRIVILEGES already covers tables the migration
-- role creates — which is why V38 and V39 carry no grant of their own.
--
-- Default privileges attach to objects created AFTER the statement that declared them, by the role
-- that declared them. That holds in production, where V31 genuinely ran. It does not hold anywhere
-- the schema arrived as a dump with V31 already recorded in flyway_schema_history: the grants were
-- captured, the default-privilege declaration was not, and the next new table is unreachable to
-- agri_app. RegistrationDraftSchemaTest's scratch database is exactly that, and it caught this —
-- the isolation test failed with "permission denied for table registration_drafts".
--
-- One idempotent statement, and this migration no longer depends on a side effect fourteen
-- migrations back still being in force.
GRANT SELECT, INSERT, UPDATE, DELETE ON registration_drafts TO agri_app;

-- "This file is spoken for until X." Photos are uploaded on select and swept 24h later if no entity
-- adopted them (MediaCleanupJob) — which would delete the photos of a 30-day draft while the draft
-- still points at them. An instant rather than a flag: it lapses on its own, so nothing has to
-- remember to clear it when a draft is submitted, deleted or expires.
ALTER TABLE uploaded_media ADD COLUMN IF NOT EXISTS retain_until TIMESTAMP NULL;
```

- [x] **Step 4: Run the test and watch it pass**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*RegistrationDraftSchemaTest'`
Expected: PASS, 3 tests.

- [x] **Step 5: Stop and report.** Do not commit.

---

### Task 2: Media retention — `retain_until` end to end

**Files:**
- Modify: `app/src/main/kotlin/com/farmerxential/agri/modules/media/data/entity/UploadedMediaEntity.kt`
- Modify: `app/src/main/kotlin/com/farmerxential/agri/modules/media/data/repository/UploadedMediaR2dbcRepository.kt`
- Modify: `app/src/main/kotlin/com/farmerxential/agri/modules/media/data/repository/UploadedMediaRepositoryAdapter.kt`
- Modify: `app/src/main/kotlin/com/farmerxential/agri/modules/media/domain/port/UploadedMediaRepositoryPort.kt`
- Modify: `app/src/main/kotlin/com/farmerxential/agri/modules/media/domain/model/UploadedMedia.kt`
- Modify: `app/src/main/kotlin/com/farmerxential/agri/modules/media/domain/usecase/MediaService.kt`
- Test: `app/src/test/kotlin/com/farmerxential/agri/media/MediaServiceRetainTest.kt`

**Interfaces:**
- Consumes: Task 1's `uploaded_media.retain_until`.
- Produces: `MediaService.retain(keys: Collection<String>, until: OffsetDateTime)` — used by Task 4. Also `UploadedMediaRepositoryPort.retainUntil(storageKeys: Collection<String>, until: LocalDateTime)`.

- [x] **Step 1: Write the failing test**

Create `app/src/test/kotlin/com/farmerxential/agri/media/MediaServiceRetainTest.kt`:

```kotlin
package com.farmerxential.agri.media

import com.farmerxential.agri.core.config.FileStorageProperties
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.infra.storage.FileStoragePort
import com.farmerxential.agri.modules.media.domain.port.UploadedMediaRepositoryPort
import com.farmerxential.agri.modules.media.domain.usecase.MediaService
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.time.OffsetDateTime

class MediaServiceRetainTest {

    private val storage: FileStoragePort = mockk(relaxed = true)
    private val repo: UploadedMediaRepositoryPort = mockk(relaxed = true)
    private val service = MediaService(storage, repo, mockk<TenantResolver>(relaxed = true), FileStorageProperties())

    @Test
    fun `retain forwards the distinct non-blank keys`() = runTest {
        val until = OffsetDateTime.now().plusDays(30)

        service.retain(listOf("a.jpg", "a.jpg", "", "  ", "b.jpg"), until)

        coVerify(exactly = 1) { repo.retainUntil(setOf("a.jpg", "b.jpg"), until.toLocalDateTime()) }
    }

    @Test
    fun `retain with nothing to retain never touches the database`() = runTest {
        service.retain(emptyList(), OffsetDateTime.now())

        coVerify(exactly = 0) { repo.retainUntil(any(), any()) }
    }
}
```

- [x] **Step 2: Run it and watch it fail**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*MediaServiceRetainTest'`
Expected: FAIL to compile — `unresolved reference: retain`.

- [x] **Step 3: Add the column to the entity and model**

In `UploadedMediaEntity.kt`, after `createdAt`:

```kotlin
    @Column("retain_until") val retainUntil: LocalDateTime? = null
```

In `UploadedMedia.kt` (domain model), add the same field:

```kotlin
    val retainUntil: LocalDateTime? = null,
```

and map it in `UploadedMediaRepositoryAdapter.toDomain()` alongside the existing fields:

```kotlin
        retainUntil = retainUntil,
```

- [x] **Step 4: Add the query and the sweep predicate**

In `UploadedMediaR2dbcRepository.kt`:

```kotlin
    @Modifying
    @Query("UPDATE uploaded_media SET retain_until = :until WHERE storage_key IN (:keys)")
    suspend fun retainUntil(keys: Collection<String>, until: LocalDateTime): Long
```

Then find the existing `findStagingOlderThan` declaration in the same file and give it an explicit
query that honours the new column (it is currently a derived query):

```kotlin
    /**
     * Staged uploads nothing adopted. A row a live draft still points at is NOT abandoned — its
     * retain_until is refreshed on every save of that draft, and lapses by itself once the draft is
     * submitted, deleted or expires.
     */
    @Query(
        """
        SELECT * FROM uploaded_media
         WHERE promoted = false
           AND created_at < :cutoff
           AND (retain_until IS NULL OR retain_until < now())
        """
    )
    fun findStagingOlderThan(cutoff: LocalDateTime): Flow<UploadedMediaEntity>
```

- [x] **Step 5: Add the port method and the adapter implementation**

In `UploadedMediaRepositoryPort.kt`:

```kotlin
    /** Hold [storageKeys] back from the staging sweep until [until]. */
    suspend fun retainUntil(storageKeys: Collection<String>, until: LocalDateTime)
```

In `UploadedMediaRepositoryAdapter.kt`:

```kotlin
    override suspend fun retainUntil(storageKeys: Collection<String>, until: LocalDateTime) {
        if (storageKeys.isEmpty()) return
        repository.retainUntil(storageKeys, until)
    }
```

- [x] **Step 6: Add `MediaService.retain`**

In `MediaService.kt`, next to `promote`:

```kotlin
    /**
     * Keep [keys] out of the staging sweep until [until] — the lifetime of the draft referencing
     * them. Idempotent and cheap: every autosave calls it, and re-stamping the same instant costs
     * one UPDATE. Unknown keys simply match no rows.
     */
    suspend fun retain(keys: Collection<String>, until: OffsetDateTime) {
        val clean = keys.filter { it.isNotBlank() }.toSet()
        if (clean.isEmpty()) return
        mediaRepo.retainUntil(clean, until.toLocalDateTime())
    }
```

- [x] **Step 7: Run the test and watch it pass**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*MediaServiceRetainTest'`
Expected: PASS, 2 tests.

- [x] **Step 8: Stop and report.** Do not commit.

---

### Task 3: Draft domain model and persistence

**Files:**
- Create: `app/.../modules/users/drafts/domain/model/RegistrationDraft.kt`
- Create: `app/.../modules/users/drafts/domain/model/RegistrationDraftSummary.kt`
- Create: `app/.../modules/users/drafts/domain/port/RegistrationDraftRepositoryPort.kt`
- Create: `app/.../modules/users/drafts/data/entity/RegistrationDraftEntity.kt`
- Create: `app/.../modules/users/drafts/data/repository/RegistrationDraftR2dbcRepository.kt`
- Create: `app/.../modules/users/drafts/data/repository/RegistrationDraftRepositoryAdapter.kt`
- Test: `app/src/test/kotlin/com/farmerxential/agri/users/drafts/RegistrationDraftRepositoryAdapterTest.kt`

(`app/...` abbreviates `app/src/main/kotlin/com/farmerxential/agri`.)

**Interfaces:**
- Consumes: Task 1's table.
- Produces: `RegistrationDraftRepositoryPort` with `create`, `update`, `findOwned`, `listOwned`, `deleteOwned`, `purgeExpired` — consumed by Tasks 4, 6 and 7. `RegistrationDraft(id, tenantId, createdBy, payload: String, currentStep: Int, version: Int, updatedAt, expiresAt)` — `payload` is a **JSON string** at this boundary; the service owns parsing.

- [x] **Step 1: Write the failing test**

Create `app/src/test/kotlin/com/farmerxential/agri/users/drafts/RegistrationDraftRepositoryAdapterTest.kt`:

```kotlin
package com.farmerxential.agri.users.drafts

import com.farmerxential.agri.modules.users.drafts.data.entity.RegistrationDraftEntity
import com.farmerxential.agri.modules.users.drafts.data.repository.RegistrationDraftR2dbcRepository
import com.farmerxential.agri.modules.users.drafts.data.repository.RegistrationDraftRepositoryAdapter
import io.mockk.coEvery
import io.mockk.mockk
import io.r2dbc.postgresql.codec.Json
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.OffsetDateTime
import java.util.UUID

class RegistrationDraftRepositoryAdapterTest {

    private val repository: RegistrationDraftR2dbcRepository = mockk(relaxed = true)
    private val adapter = RegistrationDraftRepositoryAdapter(repository)

    private val tenant = UUID.randomUUID()
    private val owner = UUID.randomUUID()
    private val draftId = UUID.randomUUID()

    private fun entity() = RegistrationDraftEntity(
        id = draftId,
        tenantId = tenant,
        createdBy = owner,
        payload = Json.of("""{"firstName":"Musa"}"""),
        currentStep = 2,
        version = 3,
        createdAt = OffsetDateTime.now(),
        updatedAt = OffsetDateTime.now(),
        expiresAt = OffsetDateTime.now().plusDays(30)
    )

    @Test
    fun `the jsonb payload arrives as a plain string`() = runTest {
        coEvery { repository.findOwned(draftId, tenant, owner) } returns entity()

        val draft = adapter.findOwned(draftId, tenant, owner)

        assertEquals("""{"firstName":"Musa"}""", draft?.payload)
        assertEquals(3, draft?.version)
        assertEquals(2, draft?.currentStep)
    }

    @Test
    fun `someone else's draft is simply absent`() = runTest {
        coEvery { repository.findOwned(draftId, tenant, owner) } returns null

        assertNull(adapter.findOwned(draftId, tenant, owner))
    }

    @Test
    fun `a stale version updates nothing and reports it`() = runTest {
        coEvery { repository.updateIfVersionMatches(any(), any(), any(), any(), any(), any()) } returns 0L

        val updated = adapter.update(
            id = draftId, tenantId = tenant, createdBy = owner,
            payload = "{}", currentStep = 1, expectedVersion = 7
        )

        assertNull(updated)
    }
}
```

- [x] **Step 2: Run it and watch it fail**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*RegistrationDraftRepositoryAdapterTest'`
Expected: FAIL to compile — the classes do not exist.

- [x] **Step 3: Write the domain model and summary**

`RegistrationDraft.kt`:

```kotlin
package com.farmerxential.agri.modules.users.drafts.domain.model

import java.time.OffsetDateTime
import java.util.UUID

/**
 * An unfinished registration. [payload] is the form's own JSON, carried as a string: this layer
 * never interprets it, and parsing it here would mean the domain had an opinion about a shape only
 * the client owns.
 */
data class RegistrationDraft(
    val id: UUID,
    val tenantId: UUID,
    val createdBy: UUID,
    val payload: String,
    val currentStep: Int,
    val version: Int,
    val updatedAt: OffsetDateTime,
    val expiresAt: OffsetDateTime
)
```

`RegistrationDraftSummary.kt`:

```kotlin
package com.farmerxential.agri.modules.users.drafts.domain.model

import java.time.OffsetDateTime
import java.util.UUID

/** A row in the drafts list. Deliberately without the payload — a list of forms is not a list view. */
data class RegistrationDraftSummary(
    val id: UUID,
    val label: String,
    val currentStep: Int,
    val updatedAt: OffsetDateTime,
    val expiresAt: OffsetDateTime
)
```

- [x] **Step 4: Write the port**

`RegistrationDraftRepositoryPort.kt`:

```kotlin
package com.farmerxential.agri.modules.users.drafts.domain.port

import com.farmerxential.agri.modules.users.drafts.domain.model.RegistrationDraft
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/**
 * Every method takes both the tenant and the owner. RLS already scopes rows to the tenant; the
 * `created_by` predicate is what scopes them to the person, which RLS cannot express — and a draft
 * holds an unverified NIN and phone number, so it is not colleague-readable.
 */
interface RegistrationDraftRepositoryPort {
    suspend fun create(draft: RegistrationDraft): RegistrationDraft
    /** Null when the version was stale, or the row is absent, or it is not the caller's. */
    suspend fun update(
        id: UUID, tenantId: UUID, createdBy: UUID,
        payload: String, currentStep: Int, expectedVersion: Int
    ): RegistrationDraft?
    suspend fun findOwned(id: UUID, tenantId: UUID, createdBy: UUID): RegistrationDraft?
    fun listOwned(tenantId: UUID, createdBy: UUID): Flow<RegistrationDraft>
    suspend fun deleteOwned(id: UUID, tenantId: UUID, createdBy: UUID): Boolean
    /** Platform-scoped: used by the nightly purge only. Returns rows removed. */
    suspend fun purgeExpired(): Long
}
```

- [x] **Step 5: Write the entity**

`RegistrationDraftEntity.kt`:

```kotlin
package com.farmerxential.agri.modules.users.drafts.data.entity

import io.r2dbc.postgresql.codec.Json
import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.OffsetDateTime
import java.util.UUID

@Table("registration_drafts")
data class RegistrationDraftEntity(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column("tenant_id") val tenantId: UUID,
    @Column("created_by") val createdBy: UUID,
    // Json, not String — see R2dbcCustomConversionsConfig on why a global String->Json converter
    // breaks every other query in the app.
    @Column("payload") val payload: Json,
    @Column("current_step") val currentStep: Int = 0,
    @Column("version") val version: Int = 1,
    @Column("created_at") val createdAt: OffsetDateTime = OffsetDateTime.now(),
    @Column("updated_at") val updatedAt: OffsetDateTime = OffsetDateTime.now(),
    @Column("expires_at") val expiresAt: OffsetDateTime
)
```

- [x] **Step 6: Write the R2DBC repository**

`RegistrationDraftR2dbcRepository.kt`:

```kotlin
package com.farmerxential.agri.modules.users.drafts.data.repository

import com.farmerxential.agri.modules.users.drafts.data.entity.RegistrationDraftEntity
import io.r2dbc.postgresql.codec.Json
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Modifying
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface RegistrationDraftR2dbcRepository : CoroutineCrudRepository<RegistrationDraftEntity, UUID> {

    /**
     * An explicit INSERT rather than `save()`: the id is assigned in Kotlin, and Spring Data reads a
     * non-null @Id as "this is an update", which would silently write nothing.
     *
     * expires_at is computed by Postgres, not by the JVM — the purge compares against the database
     * clock, so the two must be the same clock.
     */
    @Modifying
    @Query(
        """
        INSERT INTO registration_drafts (id, tenant_id, created_by, payload, current_step, expires_at)
        VALUES (:id, :tenantId, :createdBy, :payload, :currentStep, now() + interval '30 days')
        """
    )
    suspend fun insert(
        id: UUID, tenantId: UUID, createdBy: UUID, payload: Json, currentStep: Int
    ): Long

    /**
     * The compare-and-set. Zero rows means one of: stale version, not this user's, or gone — all of
     * which the caller must distinguish from a successful save, and none of which may quietly
     * overwrite a newer copy.
     */
    @Modifying
    @Query(
        """
        UPDATE registration_drafts
           SET payload = :payload, current_step = :currentStep,
               version = version + 1, updated_at = now(),
               expires_at = now() + interval '30 days'
         WHERE id = :id AND tenant_id = :tenantId AND created_by = :createdBy
           AND version = :expectedVersion
        """
    )
    suspend fun updateIfVersionMatches(
        id: UUID, tenantId: UUID, createdBy: UUID,
        payload: Json, currentStep: Int, expectedVersion: Int
    ): Long

    @Query(
        """
        SELECT * FROM registration_drafts
         WHERE id = :id AND tenant_id = :tenantId AND created_by = :createdBy
        """
    )
    suspend fun findOwned(id: UUID, tenantId: UUID, createdBy: UUID): RegistrationDraftEntity?

    @Query(
        """
        SELECT * FROM registration_drafts
         WHERE tenant_id = :tenantId AND created_by = :createdBy
         ORDER BY updated_at DESC, id
        """
    )
    fun listOwned(tenantId: UUID, createdBy: UUID): Flow<RegistrationDraftEntity>

    @Modifying
    @Query("DELETE FROM registration_drafts WHERE id = :id AND tenant_id = :tenantId AND created_by = :createdBy")
    suspend fun deleteOwned(id: UUID, tenantId: UUID, createdBy: UUID): Long

    @Modifying
    @Query("DELETE FROM registration_drafts WHERE expires_at < now()")
    suspend fun purgeExpired(): Long
}
```

- [x] **Step 7: Write the adapter**

`RegistrationDraftRepositoryAdapter.kt`:

```kotlin
package com.farmerxential.agri.modules.users.drafts.data.repository

import com.farmerxential.agri.modules.users.drafts.data.entity.RegistrationDraftEntity
import com.farmerxential.agri.modules.users.drafts.domain.model.RegistrationDraft
import com.farmerxential.agri.modules.users.drafts.domain.port.RegistrationDraftRepositoryPort
import io.r2dbc.postgresql.codec.Json
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class RegistrationDraftRepositoryAdapter(
    private val repository: RegistrationDraftR2dbcRepository
) : RegistrationDraftRepositoryPort {

    override suspend fun create(draft: RegistrationDraft): RegistrationDraft {
        repository.insert(
            id = draft.id,
            tenantId = draft.tenantId,
            createdBy = draft.createdBy,
            payload = Json.of(draft.payload),
            currentStep = draft.currentStep
        )
        // Read back rather than returning the argument: expires_at and updated_at are the database's
        // to decide, and returning a JVM-side guess would put a different instant on the client's
        // screen than the purge will act on.
        return repository.findOwned(draft.id, draft.tenantId, draft.createdBy)!!.toDomain()
    }

    override suspend fun update(
        id: UUID, tenantId: UUID, createdBy: UUID,
        payload: String, currentStep: Int, expectedVersion: Int
    ): RegistrationDraft? {
        val changed = repository.updateIfVersionMatches(
            id = id, tenantId = tenantId, createdBy = createdBy,
            payload = Json.of(payload), currentStep = currentStep, expectedVersion = expectedVersion
        )
        if (changed == 0L) return null
        return repository.findOwned(id, tenantId, createdBy)?.toDomain()
    }

    override suspend fun findOwned(id: UUID, tenantId: UUID, createdBy: UUID): RegistrationDraft? =
        repository.findOwned(id, tenantId, createdBy)?.toDomain()

    override fun listOwned(tenantId: UUID, createdBy: UUID): Flow<RegistrationDraft> =
        repository.listOwned(tenantId, createdBy).map { it.toDomain() }

    override suspend fun deleteOwned(id: UUID, tenantId: UUID, createdBy: UUID): Boolean =
        repository.deleteOwned(id, tenantId, createdBy) > 0

    override suspend fun purgeExpired(): Long = repository.purgeExpired()

    private fun RegistrationDraftEntity.toDomain() = RegistrationDraft(
        id = id,
        tenantId = tenantId,
        createdBy = createdBy,
        payload = payload.asString(),
        currentStep = currentStep,
        version = version,
        updatedAt = updatedAt,
        expiresAt = expiresAt
    )
}
```

- [x] **Step 8: Run the test and watch it pass**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*RegistrationDraftRepositoryAdapterTest'`
Expected: PASS, 3 tests.

- [x] **Step 9: Stop and report.** Do not commit.

---

### Task 3b: Repository integration tests (added during execution)

Not in the original plan. Added because Tasks 2 and 3 left every line of their SQL unexecuted by any
test — and, on inspection, so is every other repository in this codebase: `WebTestClientIntegrationTest`
binds a controller to a mocked service with no Spring context and no database, and the migration
tests only inspect schema. The compare-and-set is this feature's entire conflict story; shipping it
on a mock that returns whatever it was told to return is not a test of anything.

**Files:**
- Modify: `app/src/test/kotlin/com/farmerxential/agri/migration/MigrationTestSupport.kt` — extract `connectionFactory()` from `r2dbcClient()`
- Create: `app/src/test/kotlin/com/farmerxential/agri/users/drafts/RegistrationDraftRepositoryDatabaseTest.kt`
- Create: `app/src/test/kotlin/com/farmerxential/agri/media/UploadedMediaRepositoryDatabaseTest.kt`
- Modify: `app/src/test/kotlin/com/farmerxential/agri/migration/RegistrationDraftSchemaTest.kt` — drop the duplicated-SQL sweep test, now covered through the repository that owns the query

**Approach:** build the real Spring Data repository over the migrated scratch database, with no
Spring context:

```kotlin
R2dbcRepositoryFactory(R2dbcEntityTemplate(MigrationTestSupport.connectionFactory()))
    .getRepository(RegistrationDraftR2dbcRepository::class.java)
```

That executes the `@Query` text, the named-parameter binding, the codecs and the entity mapping
exactly as the application does — which re-issuing the SQL by hand does not.

- [x] **Step 1: `connectionFactory()` on MigrationTestSupport**, with `r2dbcClient()` delegating to it.
- [x] **Step 2: Draft repository, 6 tests** — jsonb round-trip; CAS applies and bumps the version; a
      stale version changes nothing; a colleague's draft is unreadable, unwritable and undeletable;
      `listOwned` is own-rows-only, most recent first; the purge takes expired and leaves live.
- [x] **Step 3: Media repository, 2 tests** — `IN (:keys)` marks exactly the listed rows; the sweep
      spares a held photo and still takes abandoned, expired-hold and (implicitly) promoted rows.
- [x] **Step 4: Full suite.** 317 tests, 0 failures, 0 skipped.

**Gotcha worth keeping:** `@Test fun x() = runBlocking { … }` returns whatever the last `assertThat`
returns, so the method is not `Unit`-returning and **JUnit discovers no tests at all** — Gradle
reports "No tests found for given includes" and the suite stays green while asserting nothing. Use
`runBlocking<Unit>`.

---

### Task 4: The service — CAS, labels, media retention, size cap

**Files:**
- Create: `app/.../modules/users/drafts/domain/usecase/RegistrationDraftService.kt` (interface)
- Create: `app/.../modules/users/drafts/domain/usecase/impl/RegistrationDraftServiceImpl.kt`
- Test: `app/src/test/kotlin/com/farmerxential/agri/users/drafts/RegistrationDraftServiceTest.kt`

**Interfaces:**
- CHANGED DURING EXECUTION: `RegistrationDraftRepositoryPort.create` now takes
  `(tenantId, createdBy, payload, currentStep)` instead of a whole `RegistrationDraft`. Passing a
  model meant inventing an id, an updatedAt and an expiresAt on the JVM purely for the database to
  overwrite all three, and a fabricated instant that briefly looks authoritative is how a caller
  ends up trusting it. The adapter generates the id.
- Consumes: `RegistrationDraftRepositoryPort` (Task 3), `MediaService.retain` (Task 2), `TenantResolver.resolve(String): UUID?`.
- Produces: `RegistrationDraftService` with `create`, `save`, `get`, `list`, `delete` — consumed by Task 5. Throws `ResponseStatusException` (CONFLICT / NOT_FOUND / PAYLOAD_TOO_LARGE), which `GlobalExceptionHandler` already maps.

- [x] **Step 1: Write the failing test**

Create `app/src/test/kotlin/com/farmerxential/agri/users/drafts/RegistrationDraftServiceTest.kt`:

```kotlin
package com.farmerxential.agri.users.drafts

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.media.domain.usecase.MediaService
import com.farmerxential.agri.modules.users.drafts.domain.model.RegistrationDraft
import com.farmerxential.agri.modules.users.drafts.domain.port.RegistrationDraftRepositoryPort
import com.farmerxential.agri.modules.users.drafts.domain.usecase.impl.RegistrationDraftServiceImpl
import com.fasterxml.jackson.databind.ObjectMapper
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException
import java.time.OffsetDateTime
import java.util.UUID

/**
 * The decisions worth asserting: that a stale save is refused rather than applied, that a photo a
 * draft references is held back from the sweep, and that a draft's label survives an empty form.
 */
class RegistrationDraftServiceTest {

    private val repository: RegistrationDraftRepositoryPort = mockk(relaxed = true)
    private val mediaService: MediaService = mockk(relaxed = true)
    private val tenantResolver: TenantResolver = mockk()
    private val service = RegistrationDraftServiceImpl(repository, mediaService, tenantResolver, ObjectMapper())

    private val tenantHeader = "acme"
    private val tenant = UUID.randomUUID()
    private val owner = UUID.randomUUID()
    private val draftId = UUID.randomUUID()

    init {
        coEvery { tenantResolver.resolve(tenantHeader) } returns tenant
    }

    private fun draft(payload: String, version: Int = 1) = RegistrationDraft(
        id = draftId, tenantId = tenant, createdBy = owner, payload = payload,
        currentStep = 0, version = version,
        updatedAt = OffsetDateTime.now(), expiresAt = OffsetDateTime.now().plusDays(30)
    )

    @Test
    fun `a stale version is a conflict, not a silent overwrite`() = runTest {
        coEvery { repository.update(any(), any(), any(), any(), any(), 1) } returns null
        coEvery { repository.findOwned(draftId, tenant, owner) } returns draft("{}", version = 4)

        val thrown = assertThrows<ResponseStatusException> {
            service.save(tenantHeader, owner, draftId, "{}", currentStep = 0, expectedVersion = 1)
        }

        assertEquals(HttpStatus.CONFLICT, thrown.statusCode)
    }

    @Test
    fun `a stale version on a draft that is simply gone is a 404`() = runTest {
        coEvery { repository.update(any(), any(), any(), any(), any(), 1) } returns null
        coEvery { repository.findOwned(draftId, tenant, owner) } returns null

        val thrown = assertThrows<ResponseStatusException> {
            service.save(tenantHeader, owner, draftId, "{}", currentStep = 0, expectedVersion = 1)
        }

        assertEquals(HttpStatus.NOT_FOUND, thrown.statusCode)
    }

    @Test
    fun `every photo the draft references is held back from the staging sweep`() = runTest {
        val payload = """
            {"profilePicture":"pp.jpg",
             "userProfile":{"farms":[{"farmPhoto":"one.jpg"},{"farmPhoto":"two.jpg"},{}]}}
        """.trimIndent()
        val saved = draft(payload, version = 2)
        coEvery { repository.update(any(), any(), any(), any(), any(), 1) } returns saved

        service.save(tenantHeader, owner, draftId, payload, currentStep = 1, expectedVersion = 1)

        coVerify(exactly = 1) {
            mediaService.retain(setOf("pp.jpg", "one.jpg", "two.jpg"), saved.expiresAt)
        }
    }

    @Test
    fun `an oversized payload is refused before it reaches the database`() = runTest {
        val huge = "{\"a\":\"" + "x".repeat(300 * 1024) + "\"}"

        val thrown = assertThrows<ResponseStatusException> {
            service.save(tenantHeader, owner, draftId, huge, currentStep = 0, expectedVersion = 1)
        }

        assertEquals(HttpStatus.PAYLOAD_TOO_LARGE, thrown.statusCode)
        coVerify(exactly = 0) { repository.update(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `the list label falls back from name to phone to untitled`() = runTest {
        coEvery { repository.listOwned(tenant, owner) } returns flowOf(
            draft("""{"firstName":"Musa","lastName":"Bello"}"""),
            draft("""{"phone":"08030000000"}"""),
            draft("{}")
        )

        val labels = service.list(tenantHeader, owner).map { it.label }

        assertEquals(listOf("Musa Bello", "08030000000", "Untitled draft"), labels)
    }
}
```

- [x] **Step 2: Run it and watch it fail**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*RegistrationDraftServiceTest'`
Expected: FAIL to compile — `RegistrationDraftServiceImpl` does not exist.

- [x] **Step 3: Write the service interface**

`RegistrationDraftService.kt`:

```kotlin
package com.farmerxential.agri.modules.users.drafts.domain.usecase

import com.farmerxential.agri.modules.users.drafts.domain.model.RegistrationDraft
import com.farmerxential.agri.modules.users.drafts.domain.model.RegistrationDraftSummary
import java.util.UUID

interface RegistrationDraftService {
    suspend fun create(tenantIdHeader: String, ownerId: UUID, payload: String, currentStep: Int): RegistrationDraft
    suspend fun save(
        tenantIdHeader: String, ownerId: UUID, id: UUID,
        payload: String, currentStep: Int, expectedVersion: Int
    ): RegistrationDraft
    suspend fun get(tenantIdHeader: String, ownerId: UUID, id: UUID): RegistrationDraft
    suspend fun list(tenantIdHeader: String, ownerId: UUID): List<RegistrationDraftSummary>
    suspend fun delete(tenantIdHeader: String, ownerId: UUID, id: UUID)
}
```

- [x] **Step 4: Write the implementation**

`impl/RegistrationDraftServiceImpl.kt`:

```kotlin
package com.farmerxential.agri.modules.users.drafts.domain.usecase.impl

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.media.domain.usecase.MediaService
import com.farmerxential.agri.modules.users.drafts.domain.model.RegistrationDraft
import com.farmerxential.agri.modules.users.drafts.domain.model.RegistrationDraftSummary
import com.farmerxential.agri.modules.users.drafts.domain.port.RegistrationDraftRepositoryPort
import com.farmerxential.agri.modules.users.drafts.domain.usecase.RegistrationDraftService
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

@Service
class RegistrationDraftServiceImpl(
    private val repository: RegistrationDraftRepositoryPort,
    private val mediaService: MediaService,
    private val tenantResolver: TenantResolver,
    private val objectMapper: ObjectMapper
) : RegistrationDraftService {

    override suspend fun create(
        tenantIdHeader: String, ownerId: UUID, payload: String, currentStep: Int
    ): RegistrationDraft {
        val tenant = tenant(tenantIdHeader)
        guardSize(payload)
        val created = repository.create(
            RegistrationDraft(
                id = UUID.randomUUID(),
                tenantId = tenant,
                createdBy = ownerId,
                payload = payload,
                currentStep = currentStep,
                version = 1,
                updatedAt = java.time.OffsetDateTime.now(),
                expiresAt = java.time.OffsetDateTime.now()
            )
        )
        retainReferencedMedia(created)
        return created
    }

    override suspend fun save(
        tenantIdHeader: String, ownerId: UUID, id: UUID,
        payload: String, currentStep: Int, expectedVersion: Int
    ): RegistrationDraft {
        val tenant = tenant(tenantIdHeader)
        guardSize(payload)

        val saved = repository.update(id, tenant, ownerId, payload, currentStep, expectedVersion)
        if (saved != null) {
            retainReferencedMedia(saved)
            return saved
        }

        // Nothing updated. Distinguish the two reasons, because they mean opposite things to the
        // person typing: a conflict means their work is safe but someone else's is newer, and a 404
        // means there is nothing to come back to.
        val current = repository.findOwned(id, tenant, ownerId)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Draft not found")
        throw ResponseStatusException(
            HttpStatus.CONFLICT,
            "This draft was changed elsewhere (version ${current.version}); reload before saving"
        )
    }

    override suspend fun get(tenantIdHeader: String, ownerId: UUID, id: UUID): RegistrationDraft =
        repository.findOwned(id, tenant(tenantIdHeader), ownerId)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Draft not found")

    override suspend fun list(tenantIdHeader: String, ownerId: UUID): List<RegistrationDraftSummary> =
        repository.listOwned(tenant(tenantIdHeader), ownerId)
            .map { draft ->
                RegistrationDraftSummary(
                    id = draft.id,
                    label = labelOf(draft.payload),
                    currentStep = draft.currentStep,
                    updatedAt = draft.updatedAt,
                    expiresAt = draft.expiresAt
                )
            }
            .toList()

    override suspend fun delete(tenantIdHeader: String, ownerId: UUID, id: UUID) {
        if (!repository.deleteOwned(id, tenant(tenantIdHeader), ownerId)) {
            throw ResponseStatusException(HttpStatus.NOT_FOUND, "Draft not found")
        }
    }

    private suspend fun tenant(header: String): UUID =
        tenantResolver.resolve(header)
            ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown tenant: $header")

    /**
     * A bound at the trust boundary. The payload is arbitrary client JSON stored verbatim, and 256 KB
     * is about a hundred times the largest plausible form — photos travel as keys, not bytes.
     */
    private fun guardSize(payload: String) {
        if (payload.toByteArray(Charsets.UTF_8).size > MAX_PAYLOAD_BYTES) {
            throw ResponseStatusException(
                HttpStatus.PAYLOAD_TOO_LARGE,
                "Draft payload exceeds $MAX_PAYLOAD_BYTES bytes"
            )
        }
    }

    private suspend fun retainReferencedMedia(draft: RegistrationDraft) {
        val keys = mediaKeysIn(draft.payload)
        if (keys.isNotEmpty()) mediaService.retain(keys, draft.expiresAt)
    }

    /**
     * The ONLY place the backend looks inside the payload, and it looks at exactly two paths. It
     * exists so an uploaded photo outlives the 24h staging sweep for as long as the draft holding
     * it — see MediaCleanupJob.
     *
     * Unparseable JSON yields no keys rather than throwing: a draft that cannot be introspected is
     * still a draft worth saving, and the worst case is a photo swept on the normal schedule.
     */
    private fun mediaKeysIn(payload: String): Set<String> = try {
        val root: JsonNode = objectMapper.readTree(payload)
        val keys = linkedSetOf<String>()
        root.path("profilePicture").takeIf { it.isTextual }?.asText()?.let(keys::add)
        root.path("userProfile").path("farms").forEach { farm ->
            farm.path("farmPhoto").takeIf { it.isTextual }?.asText()?.let(keys::add)
        }
        keys.filter { it.isNotBlank() }.toSet()
    } catch (e: Exception) {
        emptySet()
    }

    /**
     * Derived, never stored: a label column would still say "Musa" after the name was corrected to
     * "Musa Bello".
     */
    private fun labelOf(payload: String): String = try {
        val root = objectMapper.readTree(payload)
        val name = listOf("firstName", "lastName")
            .mapNotNull { root.path(it).takeIf { n -> n.isTextual }?.asText()?.takeIf(String::isNotBlank) }
            .joinToString(" ")
        name.ifBlank {
            root.path("phone").takeIf { it.isTextual }?.asText()?.takeIf(String::isNotBlank) ?: UNTITLED
        }
    } catch (e: Exception) {
        UNTITLED
    }

    private companion object {
        const val MAX_PAYLOAD_BYTES = 256 * 1024
        const val UNTITLED = "Untitled draft"
    }
}
```

- [x] **Step 5: Run the test and watch it pass**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*RegistrationDraftServiceTest'`
Expected: PASS, 5 tests.

- [x] **Step 6: Stop and report.** Do not commit.

---

### Task 5: The HTTP surface

**Files:**
- Create: `app/.../modules/users/drafts/dto/request/SaveRegistrationDraftRequest.kt`
- Create: `app/.../modules/users/drafts/dto/response/RegistrationDraftResponse.kt`
- Create: `app/.../modules/users/drafts/dto/response/RegistrationDraftSummaryResponse.kt`
- Create: `app/.../modules/users/drafts/controller/RegistrationDraftApi.kt`
- Create: `app/.../modules/users/drafts/controller/impl/RegistrationDraftController.kt`
- Test: `app/src/test/kotlin/com/farmerxential/agri/users/drafts/RegistrationDraftControllerTest.kt`

**Interfaces:**
- Consumes: `RegistrationDraftService` (Task 4), `CurrentUser` (`userId`, `tenantId: String`).
- Produces: `/admin-dashboard/registration-drafts` — `POST`, `PUT /{id}`, `GET`, `GET /{id}`, `DELETE /{id}`.

- [x] **Step 1: Write the failing test**

Create `app/src/test/kotlin/com/farmerxential/agri/users/drafts/RegistrationDraftControllerTest.kt`:

```kotlin
package com.farmerxential.agri.users.drafts

import com.farmerxential.agri.modules.users.drafts.controller.impl.RegistrationDraftController
import com.farmerxential.agri.modules.users.drafts.domain.model.RegistrationDraft
import com.farmerxential.agri.modules.users.drafts.domain.usecase.RegistrationDraftService
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException
import java.time.OffsetDateTime
import java.util.UUID

class RegistrationDraftControllerTest {

    private val service: RegistrationDraftService = mockk()
    private val controller = RegistrationDraftController(service)

    private val caller = com.farmerxential.agri.core.security.CurrentUser(
        userId = UUID.randomUUID(), tenantId = "acme", email = "staff@acme.test",
        roles = setOf("EXTENSION_WORKER"), sessionId = null
    )
    private val draftId = UUID.randomUUID()

    @Test
    fun `get returns the payload verbatim`() = runTest {
        coEvery { service.get("acme", caller.userId, draftId) } returns RegistrationDraft(
            id = draftId, tenantId = UUID.randomUUID(), createdBy = caller.userId,
            payload = """{"firstName":"Musa"}""", currentStep = 2, version = 3,
            updatedAt = OffsetDateTime.now(), expiresAt = OffsetDateTime.now().plusDays(30)
        )

        val response = controller.get(caller, draftId)

        assertEquals("""{"firstName":"Musa"}""", response.data?.payload)
        assertEquals(3, response.data?.version)
    }

    @Test
    fun `another user's draft surfaces as not found, not forbidden`() = runTest {
        coEvery { service.get("acme", caller.userId, draftId) } throws
            ResponseStatusException(HttpStatus.NOT_FOUND, "Draft not found")

        val thrown = assertThrows<ResponseStatusException> { controller.get(caller, draftId) }

        assertEquals(HttpStatus.NOT_FOUND, thrown.statusCode)
    }
}
```

- [x] **Step 2: Run it and watch it fail**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*RegistrationDraftControllerTest'`
Expected: FAIL to compile — `RegistrationDraftController` does not exist.

- [x] **Step 3: Write the DTOs**

`SaveRegistrationDraftRequest.kt`:

```kotlin
package com.farmerxential.agri.modules.users.drafts.dto.request

import com.fasterxml.jackson.databind.JsonNode

/**
 * [version] is the version the client believes it holds. Absent on create; required on save, which
 * is what makes two tabs detectable rather than merely unlucky.
 */
data class SaveRegistrationDraftRequest(
    val payload: JsonNode,
    val currentStep: Int = 0,
    val version: Int = 1
)
```

`RegistrationDraftResponse.kt`:

```kotlin
package com.farmerxential.agri.modules.users.drafts.dto.response

import com.farmerxential.agri.modules.users.drafts.domain.model.RegistrationDraft
import java.time.OffsetDateTime
import java.util.UUID

data class RegistrationDraftResponse(
    val id: UUID,
    val payload: String,
    val currentStep: Int,
    val version: Int,
    val updatedAt: OffsetDateTime,
    val expiresAt: OffsetDateTime
) {
    companion object {
        fun from(draft: RegistrationDraft) = RegistrationDraftResponse(
            id = draft.id,
            payload = draft.payload,
            currentStep = draft.currentStep,
            version = draft.version,
            updatedAt = draft.updatedAt,
            expiresAt = draft.expiresAt
        )
    }
}
```

`RegistrationDraftSummaryResponse.kt`:

```kotlin
package com.farmerxential.agri.modules.users.drafts.dto.response

import com.farmerxential.agri.modules.users.drafts.domain.model.RegistrationDraftSummary
import java.time.OffsetDateTime
import java.util.UUID

data class RegistrationDraftSummaryResponse(
    val id: UUID,
    val label: String,
    val currentStep: Int,
    val updatedAt: OffsetDateTime,
    val expiresAt: OffsetDateTime
) {
    companion object {
        fun from(summary: RegistrationDraftSummary) = RegistrationDraftSummaryResponse(
            id = summary.id,
            label = summary.label,
            currentStep = summary.currentStep,
            updatedAt = summary.updatedAt,
            expiresAt = summary.expiresAt
        )
    }
}
```

- [x] **Step 4: Write the API interface**

`RegistrationDraftApi.kt`:

```kotlin
package com.farmerxential.agri.modules.users.drafts.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.modules.users.drafts.dto.request.SaveRegistrationDraftRequest
import com.farmerxential.agri.modules.users.drafts.dto.response.RegistrationDraftResponse
import com.farmerxential.agri.modules.users.drafts.dto.response.RegistrationDraftSummaryResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.util.UUID

/**
 * Unfinished farmer registrations, private to whoever started them.
 *
 * Gated on FARMERS_CREATE rather than a new permission: if you may create a farmer you may draft
 * one, and a fresh permission nobody's role grants would 403 everybody on day one.
 */
@Tag(name = "Registration drafts", description = "Save and resume an in-progress farmer registration")
@RequestMapping("/admin-dashboard/registration-drafts")
interface RegistrationDraftApi {

    @Operation(summary = "Start a draft")
    @PostMapping
    @PreAuthorize(Authz.FARMERS_CREATE)
    suspend fun create(
        user: CurrentUser,
        @RequestBody request: SaveRegistrationDraftRequest
    ): ApiResponse<RegistrationDraftResponse>

    @Operation(summary = "Autosave a draft; 409 if it was changed elsewhere")
    @PutMapping("/{id}")
    @PreAuthorize(Authz.FARMERS_CREATE)
    suspend fun save(
        user: CurrentUser,
        @PathVariable id: UUID,
        @RequestBody request: SaveRegistrationDraftRequest
    ): ApiResponse<RegistrationDraftResponse>

    @Operation(summary = "List the caller's own drafts, most recently edited first")
    @GetMapping
    @PreAuthorize(Authz.FARMERS_CREATE)
    suspend fun list(user: CurrentUser): ApiResponse<List<RegistrationDraftSummaryResponse>>

    @Operation(summary = "Load a draft back into the form")
    @GetMapping("/{id}")
    @PreAuthorize(Authz.FARMERS_CREATE)
    suspend fun get(user: CurrentUser, @PathVariable id: UUID): ApiResponse<RegistrationDraftResponse>

    @Operation(summary = "Discard a draft")
    @DeleteMapping("/{id}")
    @PreAuthorize(Authz.FARMERS_CREATE)
    suspend fun delete(user: CurrentUser, @PathVariable id: UUID): ApiResponse<Nothing>
}
```

- [x] **Step 5: Write the controller**

`impl/RegistrationDraftController.kt`:

```kotlin
package com.farmerxential.agri.modules.users.drafts.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.modules.users.drafts.controller.RegistrationDraftApi
import com.farmerxential.agri.modules.users.drafts.domain.usecase.RegistrationDraftService
import com.farmerxential.agri.modules.users.drafts.dto.request.SaveRegistrationDraftRequest
import com.farmerxential.agri.modules.users.drafts.dto.response.RegistrationDraftResponse
import com.farmerxential.agri.modules.users.drafts.dto.response.RegistrationDraftSummaryResponse
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
class RegistrationDraftController(
    private val service: RegistrationDraftService
) : RegistrationDraftApi {

    override suspend fun create(
        user: CurrentUser,
        @RequestBody request: SaveRegistrationDraftRequest
    ): ApiResponse<RegistrationDraftResponse> {
        val draft = service.create(user.tenantId, user.userId, request.payload.toString(), request.currentStep)
        return ApiResponse(message = "Draft started", data = RegistrationDraftResponse.from(draft))
    }

    override suspend fun save(
        user: CurrentUser,
        @PathVariable id: UUID,
        @RequestBody request: SaveRegistrationDraftRequest
    ): ApiResponse<RegistrationDraftResponse> {
        val draft = service.save(
            tenantIdHeader = user.tenantId,
            ownerId = user.userId,
            id = id,
            payload = request.payload.toString(),
            currentStep = request.currentStep,
            expectedVersion = request.version
        )
        return ApiResponse(message = "Draft saved", data = RegistrationDraftResponse.from(draft))
    }

    override suspend fun list(user: CurrentUser): ApiResponse<List<RegistrationDraftSummaryResponse>> =
        ApiResponse(
            message = "Drafts retrieved",
            data = service.list(user.tenantId, user.userId).map(RegistrationDraftSummaryResponse::from)
        )

    override suspend fun get(user: CurrentUser, @PathVariable id: UUID): ApiResponse<RegistrationDraftResponse> =
        ApiResponse(
            message = "Draft retrieved",
            data = RegistrationDraftResponse.from(service.get(user.tenantId, user.userId, id))
        )

    override suspend fun delete(user: CurrentUser, @PathVariable id: UUID): ApiResponse<Nothing> {
        service.delete(user.tenantId, user.userId, id)
        return ApiResponse(message = "Draft discarded", data = null)
    }
}
```

- [x] **Step 6: Run the test and watch it pass**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*RegistrationDraftControllerTest'`
Expected: PASS, 2 tests.

- [x] **Step 7: Stop and report.** Do not commit.

---

### Task 6: Submit — spend the draft and the idempotency key inside the registration transaction

**Executed with idempotency keys added** (see "Scope added during execution" above). Beyond the
plan as written: `V46__idempotency_keys.sql`, an `IdempotencyKeyRepositoryPort` + `DatabaseClient`
adapter under `modules/users/idempotency/`, `claimRegistration` and `requestFingerprint` alongside
`spendDraft` in `SubmitGuards.kt` (renamed from the planned `SpendDraft.kt`), and an
`Idempotency-Key` header on `POST /admin-dashboard/users`.

The adapter uses `DatabaseClient` rather than a `CoroutineCrudRepository`: the key is
`(tenant_id, endpoint, idempotency_key)` and Spring Data R2DBC has no composite-id support. The
usual workaround — annotate one column `@Id` and never call the CRUD methods — puts a claim in the
code that is not true of the table.

**Files:**
- Modify: `app/.../modules/users/domain/usecase/RegisterUserUseCase.kt` (constructor + `execute`)
- Modify: `app/.../modules/users/domain/usecase/UsersService.kt:35` (`createUser` signature)
- Modify: `app/.../modules/users/domain/usecase/UsersServiceImpl.kt:256-257`
- Modify: `app/.../modules/users/controller/UsersApi.kt:69-74`
- Modify: `app/.../modules/users/controller/impl/UsersController.kt:99-140`
- Test: `app/src/test/kotlin/com/farmerxential/agri/users/drafts/RegistrationDraftSubmitTest.kt`

**Interfaces:**
- Consumes: `RegistrationDraftRepositoryPort.deleteOwned` (Task 3).
- Produces: `POST /admin-dashboard/users?draftId=<uuid>`; `RegisterUserUseCase.execute(request, tenantIdHeader, draftId: UUID? = null, ownerId: UUID? = null)`.

- [x] **Step 1: Write the failing test**

Create `app/src/test/kotlin/com/farmerxential/agri/users/drafts/RegistrationDraftSubmitTest.kt`:

```kotlin
package com.farmerxential.agri.users.drafts

import com.farmerxential.agri.modules.users.drafts.domain.port.RegistrationDraftRepositoryPort
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

/**
 * Registration is trivially duplicable — an impatient double-click, or a client retrying a request
 * that actually succeeded. Spending the draft inside the same transaction is what makes the second
 * attempt say "already submitted" instead of creating a second farmer.
 */
class RegistrationDraftSubmitTest {

    private val draftRepository: RegistrationDraftRepositoryPort = mockk()

    private val tenant = UUID.randomUUID()
    private val owner = UUID.randomUUID()
    private val draftId = UUID.randomUUID()

    @Test
    fun `a draft that is already gone stops the second submit`() = runTest {
        coEvery { draftRepository.deleteOwned(draftId, tenant, owner) } returns false

        // Extract the guard under test into a small function on the use case so it can be asserted
        // without standing up the whole registration transaction. See Step 3.
        val thrown = assertThrows<ResponseStatusException> {
            com.farmerxential.agri.modules.users.domain.usecase.spendDraft(
                draftRepository, draftId, tenant, owner
            )
        }

        assertEquals(HttpStatus.CONFLICT, thrown.statusCode)
    }

    @Test
    fun `a live draft is spent exactly once`() = runTest {
        coEvery { draftRepository.deleteOwned(draftId, tenant, owner) } returns true

        com.farmerxential.agri.modules.users.domain.usecase.spendDraft(
            draftRepository, draftId, tenant, owner
        )

        coVerify(exactly = 1) { draftRepository.deleteOwned(draftId, tenant, owner) }
    }
}
```

- [x] **Step 2: Run it and watch it fail**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*RegistrationDraftSubmitTest'`
Expected: FAIL to compile — `spendDraft` is unresolved.

- [x] **Step 3: Add the guard as a top-level function**

Create `app/.../modules/users/domain/usecase/SpendDraft.kt`. A top-level function, not a private
method: rule 6 permits a file of top-level functions, and this keeps the guard assertable without
constructing `RegisterUserUseCase`'s fourteen dependencies.

```kotlin
package com.farmerxential.agri.modules.users.domain.usecase

import com.farmerxential.agri.modules.users.drafts.domain.port.RegistrationDraftRepositoryPort
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

/**
 * Consume the draft this registration came from, or refuse the registration.
 *
 * Called inside RegisterUserUseCase's @Transactional block, so the farmer and the draft's
 * disappearance commit together: there is no window where the farmer exists and the draft still
 * offers to create them again, and none where the draft is gone but the registration then failed.
 */
suspend fun spendDraft(
    drafts: RegistrationDraftRepositoryPort,
    draftId: UUID,
    tenantId: UUID,
    ownerId: UUID
) {
    if (!drafts.deleteOwned(draftId, tenantId, ownerId)) {
        throw ResponseStatusException(
            HttpStatus.CONFLICT,
            "This draft was already submitted"
        )
    }
}
```

- [x] **Step 4: Run the test and watch it pass**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*RegistrationDraftSubmitTest'`
Expected: PASS, 2 tests.

- [x] **Step 5: Thread `draftId` through the use case**

In `RegisterUserUseCase.kt`, add the port to the constructor:

```kotlin
    private val registrationDrafts: com.farmerxential.agri.modules.users.drafts.domain.port.RegistrationDraftRepositoryPort,
```

and change `execute`'s signature and its first lines:

```kotlin
    @Transactional
    suspend fun execute(
        request: RegisterUserRequest<*>,
        tenantIdHeader: String,
        draftId: UUID? = null,
        ownerId: UUID? = null
    ): User {
        val tenantUuid = tenantResolver.resolve(tenantIdHeader)
            ?: throw IllegalArgumentException("Unknown tenant: $tenantIdHeader")

        // Before any writes: a spent draft means this registration already happened, and the cheapest
        // moment to find that out is before creating half of it.
        if (draftId != null && ownerId != null) {
            spendDraft(registrationDrafts, draftId, tenantUuid, ownerId)
        }
```

Leave the rest of `execute` untouched.

- [x] **Step 6: Thread it through the service**

`UsersService.kt:35` becomes:

```kotlin
    suspend fun createUser(
        tenantIdHeader: String,
        request: RegisterUserRequest<*>,
        draftId: UUID? = null,
        ownerId: UUID? = null
    ): User
```

`UsersServiceImpl.kt:256-257` becomes:

```kotlin
    override suspend fun createUser(
        tenantIdHeader: String,
        request: RegisterUserRequest<*>,
        draftId: UUID?,
        ownerId: UUID?
    ): User {
        val user = registerUserUseCase.execute(request, tenantIdHeader, draftId, ownerId)
```

Everything below that line, including the invite comment block, stays exactly as it is.

- [x] **Step 7: Thread it through the controller**

In `UsersApi.kt`, add the parameter to `createUser`:

```kotlin
    suspend fun createUser(
        @Valid @RequestBody request: RegisterUserRequest<*>,
        user: CurrentUser,
        @RequestParam(required = false) draftId: UUID?
    ): ApiResponse<User>
```

In `UsersController.kt`, mirror the signature and pass it through at the call site — the role-policy
block above it is unchanged:

```kotlin
    override suspend fun createUser(
        @Valid @RequestBody request: RegisterUserRequest<*>,
        user: CurrentUser,
        @RequestParam(required = false) draftId: UUID?
    ): ApiResponse<User> {
```

```kotlin
        val created = usersService.createUser(user.tenantId, requestToUse, draftId, user.userId)
```

A query parameter rather than a field on `RegisterUserRequest`, because that DTO is shared with
public `/auth/register`, which has no drafts.

- [x] **Step 8: Run the full suite**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test`
Expected: PASS. Existing callers of `execute` and `createUser` keep compiling because the new
parameters default to null; if any named-argument call site breaks, fix it rather than removing the
defaults.

- [x] **Step 9: Stop and report.** Do not commit.

---

### Task 7: The retention purge (drafts, 30 days; idempotency keys, 24 hours)

**Files:**
- Create: `app/.../modules/users/drafts/scheduled/RegistrationDraftRetentionJob.kt`
- Modify: `app/src/main/resources/application.yml` (add `registration.retention-cron`)
- Test: `app/src/test/kotlin/com/farmerxential/agri/users/drafts/RegistrationDraftRetentionJobTest.kt`

**Interfaces:**
- Consumes: `RegistrationDraftRepositoryPort.purgeExpired()` (Task 3).
- Produces: nothing other tasks depend on.

- [x] **Step 1: Write the failing test**

Create `app/src/test/kotlin/com/farmerxential/agri/users/drafts/RegistrationDraftRetentionJobTest.kt`:

```kotlin
package com.farmerxential.agri.users.drafts

import com.farmerxential.agri.modules.users.drafts.domain.port.RegistrationDraftRepositoryPort
import com.farmerxential.agri.modules.users.drafts.scheduled.RegistrationDraftRetentionJob
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import org.junit.jupiter.api.Test

class RegistrationDraftRetentionJobTest {

    private val repository: RegistrationDraftRepositoryPort = mockk()

    @Test
    fun `the purge runs and reports what it removed`() {
        coEvery { repository.purgeExpired() } returns 4L

        RegistrationDraftRetentionJob(repository).purge()

        coVerify(exactly = 1) { repository.purgeExpired() }
    }

    @Test
    fun `a failing purge is logged, never thrown into the scheduler`() {
        coEvery { repository.purgeExpired() } throws IllegalStateException("connection reset")

        // No assertion beyond "does not throw": an exception escaping a @Scheduled method kills
        // nothing visibly, and the next tick would be the only sign anything was wrong.
        RegistrationDraftRetentionJob(repository).purge()
    }
}
```

- [x] **Step 2: Run it and watch it fail**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*RegistrationDraftRetentionJobTest'`
Expected: FAIL to compile — `RegistrationDraftRetentionJob` does not exist.

- [x] **Step 3: Write the job**

`scheduled/RegistrationDraftRetentionJob.kt`:

```kotlin
package com.farmerxential.agri.modules.users.drafts.scheduled

import com.farmerxential.agri.core.security.TenantContext
import com.farmerxential.agri.modules.users.drafts.domain.port.RegistrationDraftRepositoryPort
import kotlinx.coroutines.runBlocking
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component

/**
 * Thirty days from the last edit, then the draft goes.
 *
 * Deleting the row is the whole job: the photos it referenced are collected by MediaCleanupJob on
 * its next hourly pass, because nothing renews their retain_until any more.
 *
 * Platform-scoped for the same reason as NotificationRetentionJob and MediaCleanupJob — finding
 * expired rows means reading across every tenant, which cannot be expressed as acting for one.
 *
 * 03:15 keeps it clear of the 03:30 and 03:45 notification purges, which share the scheduler pool
 * and hold their thread with runBlocking, and puts it after the 02:15 backup so a deleted draft is
 * already captured.
 */
@Component
class RegistrationDraftRetentionJob(
    private val repository: RegistrationDraftRepositoryPort
) {
    private val logger = LoggerFactory.getLogger(RegistrationDraftRetentionJob::class.java)

    @Scheduled(cron = "\${registration-drafts.retention-cron:0 15 3 * * *}")
    fun purge() {
        runBlocking {
            runCatching {
                TenantContext.withPlatformScope {
                    val removed = repository.purgeExpired()
                    if (removed > 0) logger.info("Registration draft purge: {} row(s) removed", removed)
                }
            }.onFailure { logger.error("Registration draft purge failed: ${it.message}", it) }
        }
    }
}
```

- [x] **Step 4: Add the configurable cron**

In `app/src/main/resources/application.yml`, immediately after the `notifications:` block's
`inbox-retention-cron` line, add a sibling top-level block:

```yaml
registration-drafts:
  # Unfinished farmer registrations, 30 days from the last edit. 03:15 — after the 02:15 backup,
  # and staggered clear of the notification purges at 03:30/03:45 that share the scheduler pool.
  retention-cron: ${REGISTRATION_DRAFTS_RETENTION_CRON:0 15 3 * * *}
```

- [x] **Step 5: Run the test and watch it pass**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*RegistrationDraftRetentionJobTest'`
Expected: PASS, 2 tests.

- [x] **Step 6: Run the whole suite, including the architecture ledger**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain test`

Expected: PASS. `ArchitectureRulesTest` is the one to watch — it fails on a new feature edge, a
`domain -> data` import, a second type in a file, or a non-canonical directory name. If it reports a
new `users -> media` edge, that entry already exists in the baseline and something else is wrong;
read the failure rather than adding to the baseline.

- [x] **Step 7: Update the docs**

- `docs/API_REFERENCE.md` — add the five `/admin-dashboard/registration-drafts` endpoints and the
  `?draftId=` parameter on `POST /admin-dashboard/users`.
- `docs/DEPLOYMENT.md` — add `REGISTRATION_DRAFTS_RETENTION_CRON` to the env table, and `V45` to the
  migration table.
- `README.md` — the migration range `V2`–`V44` becomes `V2`–`V45`.

- [x] **Step 8: Stop and report.** Do not commit.

---

## Self-review notes

**Spec coverage:** data model → Task 1; RLS and privacy → Tasks 1, 3, 5; API → Task 5; autosave
protocol/CAS → Tasks 3, 4; submit and double-submit → Task 6; photos and the staging sweep →
Task 2; expiry → Task 7; the five spec tests → Tasks 1–6 (the spec's `MediaCleanupJobTest` is
delivered as `MediaServiceRetainTest` plus the sweep predicate, since the predicate is SQL and the
retention decision is the part worth asserting in Kotlin).

**Not covered by any task, by design:** everything in the spec's *Out of scope*, and the frontend
contract (`agri-ews` is a separate repository).

**Known gap to raise before execution:** `RegisterUserUseCase` now takes a fifteenth constructor
dependency. It was already at the edge of what one class should hold; this plan adds to it rather
than splitting it, because splitting the registration transaction is a larger change than the
feature justifies and should be its own piece of work.
