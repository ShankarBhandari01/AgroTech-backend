# Notification Inbox (Phase 1) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Give every user a durable notification inbox, and make the realtime path write to it instead of throwing its messages away.

**Architecture:** A new `notifications` table holds one row per recipient, fanned out at dispatch time. `NotificationDispatcher` (in `platform`) gains an inbox sink alongside its existing outbox sink, writing through a `NotificationInboxWriter` interface declared in `contracts` and implemented by a new `modules/notifications` feature module — the split exists because the foundation may not depend on a feature, and the foundation may not own tables or endpoints. The two events the notification bell already listens for stop being ephemeral socket payloads and become real `NotificationEvent`s.

**Tech Stack:** Kotlin 2.x, Spring Boot 3.3 WebFlux, coroutines, R2DBC Postgres, Flyway, JUnit 5 + MockK, Gradle (no wrapper script — see Global Constraints).

**Spec:** `docs/superpowers/specs/2026-08-16-notification-inbox-design.md`

## Global Constraints

- **There is no `./gradlew` script in this repo.** Every Gradle command runs as:
  `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain <tasks>`
- **Commits must NOT include a `Co-Authored-By` trailer.** This repo's convention.
- **One top-level type per file, and the file is named after it.** Enforced by `ArchitectureRulesTest` rule 6 with an empty baseline. A data class and its companion helper go in separate files.
- **Layer directories are fixed:** `controller/`, `controller/impl/`, `domain/model/`, `domain/port/`, `domain/usecase/`, `domain/usecase/impl/`, `data/entity/`, `data/repository/`, `dto/request/`, `dto/response/`. `usecase` is only legal directly beneath `domain/`; `repository` and `entity` only beneath `data/`. Enforced by rule 5, empty baseline.
- **`modules/notifications` must not import another feature module.** `ArchitectureRulesTest.featureEdgeBaseline` is an exact-match set that may only shrink. Any new `notifications -> <other feature>` edge fails the build. Cross-feature needs go through `contracts` or `platform`.
- **`platform` must not import `modules.*`.** Rule 1, empty baseline.
- **A module's `domain` must not import its own `data`.** Rule 3, empty baseline. Use a port in `domain/port` and an adapter in `data/repository`.
- **Every new table gets row-level security**, copying V32's policy shape verbatim:
  `USING (tenant_id = nullif(current_setting('app.tenant_id', true), '')::uuid)` plus the same `WITH CHECK`, and both `ENABLE` and `FORCE ROW LEVEL SECURITY`.
- **Migrations are verified by running them**, against a throwaway database, before the task is done. Postgres is available locally (`psql`), and the real `agrotech` database is READ-ONLY — never migrate it.
- **Paging convention:** `page` is 1-based and defaults to 1, `limit` defaults to 20, responses use `com.farmerxential.agri.core.dto.PagedResponse<T>` wrapped in `com.farmerxential.agri.core.dto.ApiResponse<T>`.
- **Tests use `org.junit.jupiter.api.Assertions.*`, not `kotlin.test`.** `kotlin.test` is not on this project's test classpath.
- Full suite must stay green: `:app:test` is currently **149 tests, 0 failures**.

---

## File Structure

**New — `contracts` (no Spring, no table, no endpoint):**
| File | Responsibility |
|---|---|
| `contracts/.../notification/InboxEntry.kt` | The record the foundation hands over: tenant, recipient, event type, severity, title, body, link, payload, dedupe key. |
| `contracts/.../notification/InboxSeverity.kt` | `INFO / SUCCESS / WARNING / CRITICAL`, with the snake-free lowercase wire form. |
| `contracts/.../notification/NotificationInboxWriter.kt` | `suspend fun write(entries: List<InboxEntry>): Int`. The seam. |

**Modified — `contracts`:**
| File | Change |
|---|---|
| `contracts/.../identity/UserDirectory.kt` | Add `findByRolesInTenant`. |

**Modified — `platform`:**
| File | Change |
|---|---|
| `core/notifications/NotificationEvent.kt` | Add `severity`, `title`, `body`, `link`, `inboxAudienceRoles`, `writesToInbox` to the sealed interface. |
| `core/notifications/UserInvited.kt` | Implement the new members (`writesToInbox = false`). |
| `core/notifications/PasswordResetRequested.kt` | Same. |
| `core/notifications/FarmerPendingReview.kt` *(new)* | New event. |
| `core/notifications/HighRiskFarmerDetected.kt` *(new)* | New event. |
| `core/notifications/NotificationDispatcher.kt` | Resolve the inbox audience, write inbox rows, then publish realtime. |

**New — `app/modules/notifications`:**
| File | Responsibility |
|---|---|
| `domain/model/Notification.kt` | Domain model. |
| `domain/port/NotificationRepositoryPort.kt` | Port: page, count, markRead, markAllRead, delete, insertAll, purgeOlderThan. |
| `domain/usecase/NotificationService.kt` + `impl/NotificationServiceImpl.kt` | Caller-scoped reads and mutations. |
| `domain/usecase/NotificationInboxWriterAdapter.kt` | Implements the `contracts` writer over the port. |
| `domain/usecase/NotificationRetentionJob.kt` | Daily 90-day purge. |
| `data/entity/NotificationEntity.kt` | `@Table("notifications")`. |
| `data/repository/NotificationR2dbcRepository.kt` | Spring Data + `@Query` for the mutations. |
| `data/repository/NotificationRepositoryAdapter.kt` | Port implementation; `DatabaseClient` for paging. |
| `controller/NotificationApi.kt` + `controller/impl/NotificationController.kt` | The REST resource. |
| `dto/response/NotificationResponse.kt`, `UnreadCountResponse.kt`, `MarkedCountResponse.kt` | Wire shapes, one per file. |

**Modified — `app`:**
| File | Change |
|---|---|
| `modules/auth/domain/port/UserRepositoryPort.kt` | Add `findAllByTenantAndRoles`. |
| `modules/auth/data/repository/UserR2dbcRepository.kt` | The role-join query. |
| `modules/auth/data/repository/UserRepositoryAdapter.kt` | Wire it through. |
| `modules/auth/domain/usecase/UserDirectoryService.kt` | Implement `findByRolesInTenant`. |
| `modules/machinelearning/domain/usecase/PredictionEventListener.kt` | Dispatch the two new events alongside the existing broadcasts. |
| `resources/db/migration/V39__notification_inbox.sql` | The table, indexes, RLS. |

---

## Task 1: The `notifications` table

**Files:**
- Create: `app/src/main/resources/db/migration/V39__notification_inbox.sql`

**Interfaces:**
- Consumes: nothing.
- Produces: table `notifications` with columns `id, tenant_id, user_id, event_type, severity, title, body, link, payload, read_at, created_at, dedupe_key`; unique constraint `uq_notifications_dedupe (user_id, dedupe_key)`; indexes `idx_notifications_user_recent`, `idx_notifications_user_unread`.

- [ ] **Step 1: Write the migration**

Create `app/src/main/resources/db/migration/V39__notification_inbox.sql`:

```sql
-- The in-app inbox. docs/NOTIFICATIONS_PLAN.md built delivery (notification_outbox: email and
-- SMS, with retry and backoff) and listed in-app history as an explicit non-goal. This is that
-- deferred half, and it is a different table for a different reason: the outbox records an
-- attempt to hand a message to an external provider, this records that a person was told
-- something. A SENT outbox row is purged after seven days; a read notification is history.
--
-- One row per RECIPIENT, not per notification. The audience is resolved once, at dispatch. The
-- alternative — one row plus a reads join table — makes a user's history change underneath them
-- when their roles change: promote someone to ADMIN and they retroactively see last month's
-- admin notifications; demote them and their history silently disappears.

CREATE TABLE IF NOT EXISTS notifications (
    id          UUID PRIMARY KEY,
    tenant_id   UUID        NOT NULL REFERENCES tenants (id) ON DELETE CASCADE,
    -- NOT NULL, unlike notification_outbox.user_id: this table is the fanned-out result, never
    -- the broadcast that produced it.
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    event_type  TEXT        NOT NULL,
    -- Drives the bell menu's icon and colour. A column rather than something the client derives
    -- from event_type, so adding an event does not need a frontend release to render it.
    severity    TEXT        NOT NULL DEFAULT 'info',
    title       TEXT        NOT NULL,
    body        TEXT        NOT NULL,
    -- Where clicking it goes, e.g. /dashboard/farmers?id=... Null when there is nowhere useful.
    link        TEXT,
    payload     JSONB,
    read_at     TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),

    -- Unique per USER, not globally: one logical event fans out to many recipients, so a global
    -- key would let the first insert swallow the other forty-nine. Per-user makes a redispatch
    -- idempotent without making a broadcast lossy.
    dedupe_key  TEXT        NOT NULL,

    CONSTRAINT uq_notifications_dedupe UNIQUE (user_id, dedupe_key),
    CONSTRAINT notifications_severity_check
        CHECK (severity IN ('info', 'success', 'warning', 'critical'))
);

-- The list.
CREATE INDEX IF NOT EXISTS idx_notifications_user_recent
    ON notifications (user_id, created_at DESC);

-- The badge. Partial, so read rows — the overwhelming majority over time — are not in it at all.
CREATE INDEX IF NOT EXISTS idx_notifications_user_unread
    ON notifications (user_id, created_at DESC)
    WHERE read_at IS NULL;

-- Retention sweeps by age across every tenant.
CREATE INDEX IF NOT EXISTS idx_notifications_created_at
    ON notifications (created_at);

-- Row-level security, using the helpers V36 introduced rather than V32's inline expression.
-- V32 was the first table under RLS and predates them; every table since uses app_current_tenant()
-- and app_platform_scope().
--
-- The platform-scope arm is NOT optional here. NotificationRetentionJob sweeps by age across every
-- tenant, exactly like the outbox sweeper, and runs under TenantContext.withPlatformScope. Without
-- `OR app_platform_scope()` that sweep matches no rows and the purge silently does nothing
-- forever — a failure that looks identical to "there was nothing to purge".
ALTER TABLE notifications ENABLE ROW LEVEL SECURITY;
ALTER TABLE notifications FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS notifications_tenant_isolation ON notifications;

CREATE POLICY notifications_tenant_isolation ON notifications
    USING      (tenant_id = app_current_tenant() OR app_platform_scope())
    WITH CHECK (tenant_id = app_current_tenant() OR app_platform_scope());
```

- [ ] **Step 2: Run it against a throwaway database**

```bash
cd /Users/shankarbhandari/Desktop/AgriTech-Backend/agri-saas-kotlin-backend
psql -d postgres -c "DROP DATABASE IF EXISTS v39_check;" -c "CREATE DATABASE v39_check;"
psql -q -d v39_check -c "CREATE TABLE tenants (id uuid PRIMARY KEY);" \
                     -c "CREATE TABLE users (id uuid PRIMARY KEY, tenant_id uuid REFERENCES tenants(id));"
# V36 defines these; the throwaway database has no migration history, so create them by hand.
psql -q -d v39_check \
  -c "CREATE FUNCTION app_current_tenant() RETURNS uuid LANGUAGE sql STABLE AS \$\$ SELECT nullif(current_setting('app.tenant_id', true), '')::uuid \$\$;" \
  -c "CREATE FUNCTION app_platform_scope() RETURNS boolean LANGUAGE sql STABLE AS \$\$ SELECT coalesce(current_setting('app.platform_scope', true), '') = 'on' \$\$;"
psql -d v39_check -v ON_ERROR_STOP=1 -f app/src/main/resources/db/migration/V39__notification_inbox.sql
```

Expected: no `ERROR`. The stub `tenants`/`users` tables exist only to satisfy the foreign keys.

- [ ] **Step 3: Prove the constraints actually bite**

```bash
psql -d v39_check <<'SQL'
INSERT INTO tenants (id) VALUES ('11111111-1111-1111-1111-111111111111');
INSERT INTO users (id, tenant_id) VALUES ('22222222-2222-2222-2222-222222222222', '11111111-1111-1111-1111-111111111111');
-- 1. a bad severity is refused
INSERT INTO notifications (id, tenant_id, user_id, event_type, severity, title, body, dedupe_key)
VALUES (gen_random_uuid(), '11111111-1111-1111-1111-111111111111', '22222222-2222-2222-2222-222222222222',
        'Test', 'urgent', 't', 'b', 'k1');
SQL
```
Expected: `ERROR: ... violates check constraint "notifications_severity_check"`.

```bash
psql -d v39_check <<'SQL'
INSERT INTO notifications (id, tenant_id, user_id, event_type, severity, title, body, dedupe_key)
VALUES (gen_random_uuid(), '11111111-1111-1111-1111-111111111111', '22222222-2222-2222-2222-222222222222',
        'Test', 'info', 't', 'b', 'k1');
-- 2. the same dedupe key for the same user is refused
INSERT INTO notifications (id, tenant_id, user_id, event_type, severity, title, body, dedupe_key)
VALUES (gen_random_uuid(), '11111111-1111-1111-1111-111111111111', '22222222-2222-2222-2222-222222222222',
        'Test', 'info', 't', 'b', 'k1');
SQL
```
Expected: the first insert succeeds, the second fails with `duplicate key value violates unique constraint "uq_notifications_dedupe"`.

- [ ] **Step 4: Prove re-running the migration is safe, then clean up**

```bash
psql -d v39_check -v ON_ERROR_STOP=1 -f app/src/main/resources/db/migration/V39__notification_inbox.sql
psql -d postgres -c "DROP DATABASE v39_check;"
```
Expected: the second run emits only `NOTICE ... already exists, skipping` lines and no `ERROR`.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/resources/db/migration/V39__notification_inbox.sql
git commit -m "feat(db): the notification inbox table

One row per recipient rather than one row plus read receipts. The audience is
resolved once, at dispatch, so a user's history cannot change underneath them
when their roles do — promoting someone to ADMIN must not retroactively show
them last month's admin notifications, and demoting them must not delete their
history.

dedupe_key is unique per user, not globally: one event fans out to many
recipients, and a global key would let the first insert swallow the rest.

Verified against a throwaway database: both constraints reject what they should,
and the migration is re-runnable."
```

---

## Task 2: The `contracts` seam

**Files:**
- Create: `contracts/src/main/kotlin/com/farmerxential/agri/contracts/notification/InboxSeverity.kt`
- Create: `contracts/src/main/kotlin/com/farmerxential/agri/contracts/notification/InboxEntry.kt`
- Create: `contracts/src/main/kotlin/com/farmerxential/agri/contracts/notification/NotificationInboxWriter.kt`

**Interfaces:**
- Consumes: nothing.
- Produces:
  - `enum class InboxSeverity(val wire: String) { INFO("info"), SUCCESS("success"), WARNING("warning"), CRITICAL("critical") }`
  - `data class InboxEntry(tenantId: UUID, userId: UUID, eventType: String, severity: InboxSeverity, title: String, body: String, link: String?, payload: Map<String, Any?>, dedupeKey: String)`
  - `interface NotificationInboxWriter { suspend fun write(entries: List<InboxEntry>): Int }`

- [ ] **Step 1: Create the severity enum**

`contracts/src/main/kotlin/com/farmerxential/agri/contracts/notification/InboxSeverity.kt`:

```kotlin
package com.farmerxential.agri.contracts.notification

import com.fasterxml.jackson.annotation.JsonCreator
import com.fasterxml.jackson.annotation.JsonValue

/**
 * How loud a notification is. Drives the bell menu's icon and colour.
 *
 * [wire] is what goes in the column and on the wire, so the Kotlin name never leaks into JSON or
 * SQL — the CHECK constraint in V39 lists the lowercase forms.
 */
enum class InboxSeverity(@get:JsonValue val wire: String) {
    INFO("info"),
    SUCCESS("success"),
    WARNING("warning"),
    CRITICAL("critical");

    companion object {
        @JvmStatic
        @JsonCreator
        fun fromWire(value: String?): InboxSeverity? =
            value?.trim()?.lowercase()?.let { v -> entries.firstOrNull { it.wire == v } }
    }
}
```

- [ ] **Step 2: Create the entry record**

`contracts/src/main/kotlin/com/farmerxential/agri/contracts/notification/InboxEntry.kt`:

```kotlin
package com.farmerxential.agri.contracts.notification

import java.util.UUID

/**
 * One inbox row, already addressed to one person.
 *
 * The fan-out has happened by the time an entry exists: the dispatcher resolved the audience and
 * produced one of these per recipient. Nothing downstream needs to know an audience was involved.
 *
 * Lives in `contracts` because the foundation writes these and a feature module stores them, and
 * neither may depend on the other — the foundation must not name a feature (architecture rule 1),
 * and the foundation must not own a table (rule 7).
 */
data class InboxEntry(
    val tenantId: UUID,
    val userId: UUID,
    val eventType: String,
    val severity: InboxSeverity,
    val title: String,
    val body: String,
    /** Where clicking it goes, e.g. `/dashboard/farmers?id=...`. Null when there is nowhere useful. */
    val link: String? = null,
    val payload: Map<String, Any?> = emptyMap(),
    /** Unique per user. A redispatch of the same logical event must not produce a second row. */
    val dedupeKey: String
)
```

- [ ] **Step 3: Create the writer interface**

`contracts/src/main/kotlin/com/farmerxential/agri/contracts/notification/NotificationInboxWriter.kt`:

```kotlin
package com.farmerxential.agri.contracts.notification

/**
 * The seam between the dispatcher (foundation) and the inbox (feature module).
 *
 * Batched, because a single event fans out to every admin in a tenant and a row-at-a-time insert
 * would be the N+1 that batching exists to avoid.
 *
 * @return how many rows were actually inserted. Lower than `entries.size` means the dedupe
 *         constraint rejected the difference, which is success, not failure — it is what makes a
 *         redispatch idempotent.
 */
interface NotificationInboxWriter {
    suspend fun write(entries: List<InboxEntry>): Int
}
```

- [ ] **Step 4: Verify contracts compiles**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :contracts:compileKotlin -q`
Expected: no output (success).

- [ ] **Step 5: Commit**

```bash
git add contracts/src/main/kotlin/com/farmerxential/agri/contracts/notification/
git commit -m "feat(contracts): the notification inbox seam

The dispatcher lives in the foundation and the inbox owns a table and a REST
resource. The foundation may not depend on a feature module, and may not declare
tables or endpoints, so the two meet on contracts — the same shape UserDirectory
and TenantDirectory use, which is how the auth<->audit cycle was broken.

Batched write, because one event fans out to every admin in a tenant."
```

---

## Task 3: Audience resolution — users by role

**Files:**
- Modify: `contracts/src/main/kotlin/com/farmerxential/agri/contracts/identity/UserDirectory.kt`
- Modify: `app/src/main/kotlin/com/farmerxential/agri/modules/auth/domain/port/UserRepositoryPort.kt`
- Modify: `app/src/main/kotlin/com/farmerxential/agri/modules/auth/data/repository/UserR2dbcRepository.kt`
- Modify: `app/src/main/kotlin/com/farmerxential/agri/modules/auth/data/repository/UserRepositoryAdapter.kt`
- Modify: `app/src/main/kotlin/com/farmerxential/agri/modules/auth/domain/usecase/UserDirectoryService.kt`
- Test: `app/src/test/kotlin/com/farmerxential/agri/notifications/UserDirectoryAudienceTest.kt`

**Interfaces:**
- Consumes: `com.farmerxential.agri.contracts.identity.UserBrief(id, firstName, lastName, email, phone)`.
- Produces:
  - `UserDirectory.findByRolesInTenant(tenantId: UUID, roles: Collection<String>): List<UserBrief>`
  - `UserRepositoryPort.findAllByTenantAndRoles(tenantId: UUID, roles: Collection<String>): Flow<User>`

- [ ] **Step 1: Write the failing test**

Create `app/src/test/kotlin/com/farmerxential/agri/notifications/UserDirectoryAudienceTest.kt`:

```kotlin
package com.farmerxential.agri.notifications

import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.auth.domain.usecase.UserDirectoryService
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID

class UserDirectoryAudienceTest {

    private lateinit var users: UserRepositoryPort
    private lateinit var directory: UserDirectoryService

    private val tenantId = UUID.randomUUID()

    @BeforeEach
    fun setUp() {
        users = mockk()
        directory = UserDirectoryService(users)
    }

    // User's non-defaulted parameters are tenantId, firstName, lastName, phone and passwordHash.
    private fun user(first: String) = User(
        id = UUID.randomUUID(),
        tenantId = tenantId,
        firstName = first,
        lastName = "Admin",
        email = "$first@example.test",
        phone = "+2348000000000",
        passwordHash = "irrelevant"
    )

    @Test
    fun `resolves every user holding any of the named roles`() = runTest {
        val roles = listOf("ADMIN", "OWNER")
        every { users.findAllByTenantAndRoles(tenantId, roles) } returns flowOf(user("ada"), user("obi"))

        val result = directory.findByRolesInTenant(tenantId, roles)

        assertEquals(2, result.size)
        assertEquals("ada@example.test", result[0].email)
    }

    @Test
    fun `an empty role list means every user in the tenant`() = runTest {
        every { users.findAllByTenantAndRoles(tenantId, emptyList()) } returns flowOf(user("ada"))

        val result = directory.findByRolesInTenant(tenantId, emptyList())

        assertEquals(1, result.size)
    }
}
```

- [ ] **Step 2: Run it to verify it fails**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*UserDirectoryAudienceTest*' -q`
Expected: compilation failure — `findAllByTenantAndRoles` and `findByRolesInTenant` do not exist.

- [ ] **Step 3: Add the contract method**

In `contracts/.../identity/UserDirectory.kt`, add inside the interface:

```kotlin
    /**
     * Everyone in [tenantId] holding at least one of [roles], for fanning a notification out to an
     * audience. An EMPTY collection means every user in the tenant — matching the convention
     * NotificationPayload.audienceRoles already uses, where null or empty is "everyone".
     */
    suspend fun findByRolesInTenant(tenantId: UUID, roles: Collection<String>): List<UserBrief>
```

- [ ] **Step 4: Add the port method**

In `app/.../auth/domain/port/UserRepositoryPort.kt`, add:

```kotlin
    /** Users in the tenant holding any of [roles]; an empty collection means all of them. */
    fun findAllByTenantAndRoles(tenantId: UUID, roles: Collection<String>): Flow<User>
```

- [ ] **Step 5: Add the query**

In `app/.../auth/data/repository/UserR2dbcRepository.kt`, add:

```kotlin
    /**
     * The audience behind a fanned-out notification.
     *
     * `:roles` arrives as a Postgres array so one query covers any number of role names; the
     * `cardinality(...) = 0` arm is what makes an empty array mean "everyone in the tenant"
     * rather than "nobody", which is the convention audienceRoles already uses elsewhere.
     *
     * DISTINCT because user_roles is many-to-many: a user who is both ADMIN and OWNER must appear
     * once, or they get two copies of every notification.
     */
    @Query(
        """
        SELECT DISTINCT u.* FROM users u
        WHERE u.tenant_id = :tenantId
          AND u.status = 'active'
          AND (
                cardinality(:roles) = 0
                OR EXISTS (
                    SELECT 1 FROM user_roles ur
                    JOIN roles r ON r.id = ur.role_id
                    WHERE ur.user_id = u.id AND r.name = ANY(:roles)
                )
              )
        """
    )
    fun findAllByTenantAndRoles(tenantId: UUID, roles: Array<String>): Flow<UserEntity>
```

- [ ] **Step 6: Wire the adapter**

In `app/.../auth/data/repository/UserRepositoryAdapter.kt`, add (matching how the neighbouring methods map entity to domain — read one first and copy its mapping call):

```kotlin
    override fun findAllByTenantAndRoles(tenantId: UUID, roles: Collection<String>): Flow<User> =
        repository.findAllByTenantAndRoles(tenantId, roles.toTypedArray()).map { it.toDomain() }
```

- [ ] **Step 7: Implement the directory method**

In `app/.../auth/domain/usecase/UserDirectoryService.kt`, add:

```kotlin
    override suspend fun findByRolesInTenant(tenantId: UUID, roles: Collection<String>): List<UserBrief> =
        users.findAllByTenantAndRoles(tenantId, roles).toList().mapNotNull { it.toBrief() }
```

- [ ] **Step 8: Run the test**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*UserDirectoryAudienceTest*' -q`
Expected: PASS, 2 tests.

- [ ] **Step 9: Verify the SQL against a real database**

The unit test mocks the repository, so the SQL above is unproven. Check it parses and behaves:

```bash
psql -d agrotech -qtAc "
SELECT DISTINCT u.email FROM users u
WHERE u.tenant_id = (SELECT id FROM tenants LIMIT 1)
  AND u.status = 'active'
  AND (cardinality(ARRAY['ADMIN','OWNER']::text[]) = 0
       OR EXISTS (SELECT 1 FROM user_roles ur JOIN roles r ON r.id = ur.role_id
                  WHERE ur.user_id = u.id AND r.name = ANY(ARRAY['ADMIN','OWNER']::text[])))
LIMIT 5;"
```
Expected: rows, or an empty result — but **no** SQL error. This database is READ-ONLY; the query above only reads. Then run the same statement with `ARRAY[]::text[]` and confirm it returns *more* rows (everyone), proving the empty-array arm.

- [ ] **Step 10: Run the full suite and commit**

```bash
java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test -q
git add contracts/ app/src/main/kotlin/com/farmerxential/agri/modules/auth/ app/src/test/kotlin/com/farmerxential/agri/notifications/
git commit -m "feat(identity): resolve a notification audience by role

UserDirectory could only look users up by id, but a notification targets a role
— every ADMIN in the tenant — and the fan-out has to turn that into a list of
people before it can write a row per person.

An empty role collection means everyone in the tenant, matching the convention
NotificationPayload.audienceRoles already uses. DISTINCT because user_roles is
many-to-many: someone who is both ADMIN and OWNER must not get two copies."
```

---

## Task 4: The inbox feature module — storage

**Files:**
- Create: `app/src/main/kotlin/com/farmerxential/agri/modules/notifications/domain/model/Notification.kt`
- Create: `app/src/main/kotlin/com/farmerxential/agri/modules/notifications/domain/port/NotificationRepositoryPort.kt`
- Create: `app/src/main/kotlin/com/farmerxential/agri/modules/notifications/data/entity/NotificationEntity.kt`
- Create: `app/src/main/kotlin/com/farmerxential/agri/modules/notifications/data/repository/NotificationR2dbcRepository.kt`
- Create: `app/src/main/kotlin/com/farmerxential/agri/modules/notifications/data/repository/NotificationRepositoryAdapter.kt`

**Interfaces:**
- Consumes: `InboxSeverity` (Task 2).
- Produces:
  - `data class Notification(id: UUID?, tenantId: UUID, userId: UUID, eventType: String, severity: InboxSeverity, title: String, body: String, link: String?, payload: String?, readAt: OffsetDateTime?, createdAt: OffsetDateTime, dedupeKey: String)`
  - `NotificationRepositoryPort` with: `insertIfAbsent(n: Notification): Boolean`, `findPage(userId: UUID, unreadOnly: Boolean, limit: Int, offset: Int): Flow<Notification>`, `count(userId: UUID, unreadOnly: Boolean): Long`, `markRead(id: UUID, userId: UUID): Notification?`, `markAllRead(userId: UUID): Long`, `delete(id: UUID, userId: UUID): Boolean`, `purgeOlderThan(cutoff: OffsetDateTime): Long`

- [ ] **Step 1: Create the domain model**

```kotlin
package com.farmerxential.agri.modules.notifications.domain.model

import com.farmerxential.agri.contracts.notification.InboxSeverity
import java.time.OffsetDateTime
import java.util.UUID

data class Notification(
    val id: UUID? = null,
    val tenantId: UUID,
    val userId: UUID,
    val eventType: String,
    val severity: InboxSeverity,
    val title: String,
    val body: String,
    val link: String? = null,
    /** Raw JSON, kept as a string so the domain never names the driver's Json type. */
    val payload: String? = null,
    val readAt: OffsetDateTime? = null,
    val createdAt: OffsetDateTime = OffsetDateTime.now(),
    val dedupeKey: String
)
```

- [ ] **Step 2: Create the port**

```kotlin
package com.farmerxential.agri.modules.notifications.domain.port

import com.farmerxential.agri.modules.notifications.domain.model.Notification
import kotlinx.coroutines.flow.Flow
import java.time.OffsetDateTime
import java.util.UUID

interface NotificationRepositoryPort {
    /** @return false when the (user, dedupe_key) pair already exists — a redispatch, not an error. */
    suspend fun insertIfAbsent(notification: Notification): Boolean

    fun findPage(userId: UUID, unreadOnly: Boolean, limit: Int, offset: Int): Flow<Notification>

    suspend fun count(userId: UUID, unreadOnly: Boolean): Long

    /** userId is a parameter, not an assumption: another user's id must miss, not leak. */
    suspend fun markRead(id: UUID, userId: UUID): Notification?

    /** @return how many were still unread. */
    suspend fun markAllRead(userId: UUID): Long

    suspend fun delete(id: UUID, userId: UUID): Boolean

    suspend fun purgeOlderThan(cutoff: OffsetDateTime): Long
}
```

- [ ] **Step 3: Create the entity**

```kotlin
package com.farmerxential.agri.modules.notifications.data.entity

import io.r2dbc.postgresql.codec.Json
import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.OffsetDateTime
import java.util.UUID

@Table("notifications")
data class NotificationEntity(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column("tenant_id") val tenantId: UUID,
    @Column("user_id") val userId: UUID,
    @Column("event_type") val eventType: String,
    @Column("severity") val severity: String,
    @Column("title") val title: String,
    @Column("body") val body: String,
    @Column("link") val link: String? = null,
    // Json, not String: R2dbcCustomConversionsConfig documents at length why a global
    // String->Json converter breaks every other query in the app.
    @Column("payload") val payload: Json? = null,
    @Column("read_at") val readAt: OffsetDateTime? = null,
    @Column("created_at") val createdAt: OffsetDateTime = OffsetDateTime.now(),
    @Column("dedupe_key") val dedupeKey: String
)
```

- [ ] **Step 4: Create the Spring Data repository**

```kotlin
package com.farmerxential.agri.modules.notifications.data.repository

import com.farmerxential.agri.modules.notifications.data.entity.NotificationEntity
import io.r2dbc.postgresql.codec.Json
import org.springframework.data.r2dbc.repository.Modifying
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.time.OffsetDateTime
import java.util.UUID

@Repository
interface NotificationR2dbcRepository : CoroutineCrudRepository<NotificationEntity, UUID> {

    /**
     * ON CONFLICT DO NOTHING rather than a check-then-insert: two dispatches racing for the same
     * (user, dedupe_key) is exactly the interleaving a SELECT-then-INSERT loses.
     */
    @Modifying
    @Query(
        """
        INSERT INTO notifications
            (id, tenant_id, user_id, event_type, severity, title, body, link, payload, created_at, dedupe_key)
        VALUES
            (:id, :tenantId, :userId, :eventType, :severity, :title, :body, :link, :payload, :createdAt, :dedupeKey)
        ON CONFLICT (user_id, dedupe_key) DO NOTHING
        """
    )
    suspend fun insertIfAbsent(
        id: UUID, tenantId: UUID, userId: UUID, eventType: String, severity: String,
        title: String, body: String, link: String?, payload: Json?,
        createdAt: OffsetDateTime, dedupeKey: String
    ): Long

    @Modifying
    @Query("UPDATE notifications SET read_at = now() WHERE id = :id AND user_id = :userId AND read_at IS NULL")
    suspend fun markRead(id: UUID, userId: UUID): Long

    @Modifying
    @Query("UPDATE notifications SET read_at = now() WHERE user_id = :userId AND read_at IS NULL")
    suspend fun markAllRead(userId: UUID): Long

    @Modifying
    @Query("DELETE FROM notifications WHERE id = :id AND user_id = :userId")
    suspend fun deleteOwned(id: UUID, userId: UUID): Long

    @Modifying
    @Query("DELETE FROM notifications WHERE created_at < :cutoff")
    suspend fun purgeOlderThan(cutoff: OffsetDateTime): Long

    suspend fun findByIdAndUserId(id: UUID, userId: UUID): NotificationEntity?
}
```

- [ ] **Step 5: Create the adapter**

```kotlin
package com.farmerxential.agri.modules.notifications.data.repository

import com.farmerxential.agri.contracts.notification.InboxSeverity
import com.farmerxential.agri.modules.notifications.data.entity.NotificationEntity
import com.farmerxential.agri.modules.notifications.domain.model.Notification
import com.farmerxential.agri.modules.notifications.domain.port.NotificationRepositoryPort
import io.r2dbc.postgresql.codec.Json
import io.r2dbc.spi.Readable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.reactive.asFlow
import kotlinx.coroutines.reactor.awaitSingle
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Component
import java.time.OffsetDateTime
import java.util.UUID

@Component
class NotificationRepositoryAdapter(
    private val repository: NotificationR2dbcRepository,
    private val client: DatabaseClient
) : NotificationRepositoryPort {

    override suspend fun insertIfAbsent(notification: Notification): Boolean =
        repository.insertIfAbsent(
            id = notification.id ?: UUID.randomUUID(),
            tenantId = notification.tenantId,
            userId = notification.userId,
            eventType = notification.eventType,
            severity = notification.severity.wire,
            title = notification.title,
            body = notification.body,
            link = notification.link,
            payload = notification.payload?.let { Json.of(it) },
            createdAt = notification.createdAt,
            dedupeKey = notification.dedupeKey
        ) > 0

    override fun findPage(userId: UUID, unreadOnly: Boolean, limit: Int, offset: Int): Flow<Notification> {
        val sql = """
            SELECT * FROM notifications
             WHERE user_id = :userId ${if (unreadOnly) "AND read_at IS NULL" else ""}
             -- id breaks ties so the same page is the same page on every request.
             ORDER BY created_at DESC, id
             LIMIT :limit OFFSET :offset
        """.trimIndent()
        return client.sql(sql)
            .bind("userId", userId)
            .bind("limit", limit)
            .bind("offset", offset)
            .map { row: Readable -> row.toNotification() }
            .all()
            .asFlow()
    }

    override suspend fun count(userId: UUID, unreadOnly: Boolean): Long {
        val sql = "SELECT COUNT(*) AS total FROM notifications WHERE user_id = :userId" +
            if (unreadOnly) " AND read_at IS NULL" else ""
        return client.sql(sql)
            .bind("userId", userId)
            .map { row -> (row.get("total") as Number).toLong() }
            .one()
            .awaitSingle()
    }

    override suspend fun markRead(id: UUID, userId: UUID): Notification? {
        // Re-read rather than trusting the update count: marking an already-read notification is
        // idempotent, so 0 rows updated still means "here is your notification", not "not found".
        repository.markRead(id, userId)
        return repository.findByIdAndUserId(id, userId)?.toDomain()
    }

    override suspend fun markAllRead(userId: UUID): Long = repository.markAllRead(userId)

    override suspend fun delete(id: UUID, userId: UUID): Boolean = repository.deleteOwned(id, userId) > 0

    override suspend fun purgeOlderThan(cutoff: OffsetDateTime): Long = repository.purgeOlderThan(cutoff)

    private fun Readable.toNotification() = Notification(
        id = get("id", UUID::class.java),
        tenantId = get("tenant_id", UUID::class.java)!!,
        userId = get("user_id", UUID::class.java)!!,
        eventType = get("event_type", String::class.java) ?: "",
        severity = InboxSeverity.fromWire(get("severity", String::class.java)) ?: InboxSeverity.INFO,
        title = get("title", String::class.java) ?: "",
        body = get("body", String::class.java) ?: "",
        link = get("link", String::class.java),
        payload = get("payload", Json::class.java)?.asString(),
        readAt = get("read_at", OffsetDateTime::class.java),
        createdAt = get("created_at", OffsetDateTime::class.java) ?: OffsetDateTime.now(),
        dedupeKey = get("dedupe_key", String::class.java) ?: ""
    )

    private fun NotificationEntity.toDomain() = Notification(
        id = id, tenantId = tenantId, userId = userId, eventType = eventType,
        severity = InboxSeverity.fromWire(severity) ?: InboxSeverity.INFO,
        title = title, body = body, link = link, payload = payload?.asString(),
        readAt = readAt, createdAt = createdAt, dedupeKey = dedupeKey
    )
}
```

**Note on `.map { row: Readable -> ... }`:** `DatabaseClient`'s single-argument `map` overload is typed `Function<in Readable, R>`, not `Function<Row, R>`. A `Row`-typed lambda matches neither overload and fails to compile. This exact mistake cost a compile cycle in the intervention work — do not "fix" `Readable` to `Row`.

- [ ] **Step 6: Compile**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:compileKotlin -q`
Expected: no output.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/com/farmerxential/agri/modules/notifications/
git commit -m "feat(notifications): inbox storage

Insert is ON CONFLICT DO NOTHING on (user_id, dedupe_key) rather than
check-then-insert: two dispatches racing for the same pair is exactly the
interleaving a SELECT-then-INSERT loses.

Every mutation takes the user id as a parameter as well as the row id. RLS
already scopes to the tenant, but a notification belongs to one person inside
that tenant, and 'my colleague's id' must miss rather than leak."
```

---

## Task 5: The inbox service and the writer adapter

**Files:**
- Create: `app/src/main/kotlin/com/farmerxential/agri/modules/notifications/domain/usecase/NotificationService.kt`
- Create: `app/src/main/kotlin/com/farmerxential/agri/modules/notifications/domain/usecase/impl/NotificationServiceImpl.kt`
- Create: `app/src/main/kotlin/com/farmerxential/agri/modules/notifications/domain/usecase/NotificationInboxWriterAdapter.kt`
- Test: `app/src/test/kotlin/com/farmerxential/agri/notifications/NotificationServiceTest.kt`

**Interfaces:**
- Consumes: `NotificationRepositoryPort` (Task 4), `InboxEntry` / `NotificationInboxWriter` (Task 2).
- Produces:
  - `NotificationService`: `list(userId, unreadOnly, page, limit): PagedResponse<Notification>`, `unreadCount(userId): Long`, `markRead(userId, id): Notification`, `markAllRead(userId): Long`, `dismiss(userId, id)`
  - `NotificationInboxWriterAdapter : NotificationInboxWriter`

- [ ] **Step 1: Write the failing test**

Create `app/src/test/kotlin/com/farmerxential/agri/notifications/NotificationServiceTest.kt`:

```kotlin
package com.farmerxential.agri.notifications

import com.farmerxential.agri.contracts.notification.InboxEntry
import com.farmerxential.agri.contracts.notification.InboxSeverity
import com.farmerxential.agri.modules.notifications.domain.model.Notification
import com.farmerxential.agri.modules.notifications.domain.port.NotificationRepositoryPort
import com.farmerxential.agri.modules.notifications.domain.usecase.NotificationInboxWriterAdapter
import com.farmerxential.agri.modules.notifications.domain.usecase.impl.NotificationServiceImpl
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

class NotificationServiceTest {

    private lateinit var repository: NotificationRepositoryPort
    private lateinit var service: NotificationServiceImpl
    private lateinit var writer: NotificationInboxWriterAdapter

    private val userId = UUID.randomUUID()
    private val tenantId = UUID.randomUUID()
    private val notificationId = UUID.randomUUID()

    @BeforeEach
    fun setUp() {
        repository = mockk()
        service = NotificationServiceImpl(repository)
        writer = NotificationInboxWriterAdapter(repository)
    }

    private fun row() = Notification(
        id = notificationId, tenantId = tenantId, userId = userId,
        eventType = "FarmerPendingReview", severity = InboxSeverity.WARNING,
        title = "Farmer pending review", body = "Ada was registered", dedupeKey = "k1"
    )

    @Test
    fun `list clamps the page size and turns page into an offset`() = runTest {
        every { repository.findPage(userId, false, 100, 200) } returns flowOf(row())
        coEvery { repository.count(userId, false) } returns 1

        val result = service.list(userId, unreadOnly = false, page = 3, limit = 5000)

        assertEquals(100, result.limit)
        assertEquals(3, result.page)
        assertEquals(1, result.total)
    }

    @Test
    fun `marking another user's notification is a 404, not a silent no-op`() = runTest {
        coEvery { repository.markRead(notificationId, userId) } returns null

        val error = assertThrows<ResponseStatusException> { service.markRead(userId, notificationId) }

        assertEquals(HttpStatus.NOT_FOUND, error.statusCode)
    }

    @Test
    fun `dismissing a notification that is not yours is a 404`() = runTest {
        coEvery { repository.delete(notificationId, userId) } returns false

        val error = assertThrows<ResponseStatusException> { service.dismiss(userId, notificationId) }

        assertEquals(HttpStatus.NOT_FOUND, error.statusCode)
    }

    @Test
    fun `the writer inserts one row per entry and reports how many landed`() = runTest {
        val entries = listOf(entry("a"), entry("b"), entry("c"))
        val captured = mutableListOf<Notification>()
        coEvery { repository.insertIfAbsent(capture(captured)) } returnsMany listOf(true, true, false)

        val written = writer.write(entries)

        // The third was a duplicate the unique constraint rejected — success, not failure.
        assertEquals(2, written)
        assertEquals(3, captured.size)
        assertTrue(captured.all { it.tenantId == tenantId })
    }

    @Test
    fun `the writer tolerates an empty batch without touching the repository`() = runTest {
        assertEquals(0, writer.write(emptyList()))
        coVerify(exactly = 0) { repository.insertIfAbsent(any()) }
    }

    private fun entry(key: String) = InboxEntry(
        tenantId = tenantId, userId = UUID.randomUUID(), eventType = "FarmerPendingReview",
        severity = InboxSeverity.WARNING, title = "t", body = "b", dedupeKey = key
    )
}
```

- [ ] **Step 2: Run it to verify it fails**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*NotificationServiceTest*' -q`
Expected: compilation failure — the service and adapter do not exist.

- [ ] **Step 3: Create the service interface**

```kotlin
package com.farmerxential.agri.modules.notifications.domain.usecase

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.notifications.domain.model.Notification
import java.util.UUID

/**
 * Every method takes the caller's user id and every query filters on it. RLS scopes rows to the
 * tenant; this is what scopes them to the person, which RLS cannot express.
 */
interface NotificationService {
    suspend fun list(userId: UUID, unreadOnly: Boolean, page: Int, limit: Int): PagedResponse<Notification>
    suspend fun unreadCount(userId: UUID): Long
    suspend fun markRead(userId: UUID, id: UUID): Notification
    suspend fun markAllRead(userId: UUID): Long
    suspend fun dismiss(userId: UUID, id: UUID)
}
```

- [ ] **Step 4: Create the implementation**

```kotlin
package com.farmerxential.agri.modules.notifications.domain.usecase.impl

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.notifications.domain.model.Notification
import com.farmerxential.agri.modules.notifications.domain.port.NotificationRepositoryPort
import com.farmerxential.agri.modules.notifications.domain.usecase.NotificationService
import kotlinx.coroutines.flow.toList
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

@Service
class NotificationServiceImpl(
    private val repository: NotificationRepositoryPort
) : NotificationService {

    override suspend fun list(userId: UUID, unreadOnly: Boolean, page: Int, limit: Int): PagedResponse<Notification> {
        // Clamped, not trusted: limit=100000 is one request that holds a connection from a pool
        // the whole application shares.
        val safeLimit = limit.coerceIn(1, MAX_PAGE_SIZE)
        val safePage = page.coerceAtLeast(1)
        return PagedResponse(
            data = repository.findPage(userId, unreadOnly, safeLimit, (safePage - 1) * safeLimit).toList(),
            page = safePage,
            limit = safeLimit,
            total = repository.count(userId, unreadOnly)
        )
    }

    override suspend fun unreadCount(userId: UUID): Long = repository.count(userId, unreadOnly = true)

    override suspend fun markRead(userId: UUID, id: UUID): Notification =
        repository.markRead(id, userId)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Notification $id not found")

    override suspend fun markAllRead(userId: UUID): Long = repository.markAllRead(userId)

    override suspend fun dismiss(userId: UUID, id: UUID) {
        if (!repository.delete(id, userId)) {
            throw ResponseStatusException(HttpStatus.NOT_FOUND, "Notification $id not found")
        }
    }

    private companion object {
        const val MAX_PAGE_SIZE = 100
    }
}
```

- [ ] **Step 5: Create the writer adapter**

```kotlin
package com.farmerxential.agri.modules.notifications.domain.usecase

import com.farmerxential.agri.contracts.notification.InboxEntry
import com.farmerxential.agri.contracts.notification.NotificationInboxWriter
import com.farmerxential.agri.modules.notifications.domain.model.Notification
import com.farmerxential.agri.modules.notifications.domain.port.NotificationRepositoryPort
import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/**
 * The feature module's side of the foundation's [NotificationInboxWriter]. Spring injects this
 * into NotificationDispatcher, which knows only the interface — that is what keeps the foundation
 * from naming a feature module (architecture rule 1) while the feature keeps the table (rule 7).
 */
@Component
class NotificationInboxWriterAdapter(
    private val repository: NotificationRepositoryPort,
    private val objectMapper: ObjectMapper = ObjectMapper()
) : NotificationInboxWriter {

    private val logger = LoggerFactory.getLogger(NotificationInboxWriterAdapter::class.java)

    override suspend fun write(entries: List<InboxEntry>): Int {
        if (entries.isEmpty()) return 0
        var written = 0
        for (entry in entries) {
            val inserted = repository.insertIfAbsent(
                Notification(
                    tenantId = entry.tenantId,
                    userId = entry.userId,
                    eventType = entry.eventType,
                    severity = entry.severity,
                    title = entry.title,
                    body = entry.body,
                    link = entry.link,
                    payload = entry.payload.takeIf { it.isNotEmpty() }?.let { objectMapper.writeValueAsString(it) },
                    dedupeKey = entry.dedupeKey
                )
            )
            if (inserted) written++
        }
        if (written < entries.size) {
            // Not a warning: the gap is the dedupe constraint doing its job on a redispatch.
            logger.debug("Inbox write: {} of {} entries were new", written, entries.size)
        }
        return written
    }
}
```

- [ ] **Step 6: Run the test**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*NotificationServiceTest*' -q`
Expected: PASS, 5 tests.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/kotlin/com/farmerxential/agri/modules/notifications/ app/src/test/kotlin/com/farmerxential/agri/notifications/NotificationServiceTest.kt
git commit -m "feat(notifications): inbox service and the foundation's writer

Reading someone else's notification id returns 404 rather than succeeding
quietly. RLS scopes rows to the tenant, but a notification belongs to one person
inside it, which RLS cannot express — so every query carries the user id too.

A write that inserts fewer rows than it was given is success: the difference is
the dedupe constraint absorbing a redispatch."
```

---

## Task 6: The REST resource

**Files:**
- Create: `app/src/main/kotlin/com/farmerxential/agri/modules/notifications/dto/response/NotificationResponse.kt`
- Create: `app/src/main/kotlin/com/farmerxential/agri/modules/notifications/dto/response/UnreadCountResponse.kt`
- Create: `app/src/main/kotlin/com/farmerxential/agri/modules/notifications/dto/response/MarkedCountResponse.kt`
- Create: `app/src/main/kotlin/com/farmerxential/agri/modules/notifications/controller/NotificationApi.kt`
- Create: `app/src/main/kotlin/com/farmerxential/agri/modules/notifications/controller/impl/NotificationController.kt`

**Interfaces:**
- Consumes: `NotificationService` (Task 5), `com.farmerxential.agri.core.security.CurrentUser` (fields: `userId: UUID`, `tenantId: String`, `email: String?`, `roles: Set<String>`, `sessionId: String?`).
- Produces: the five endpoints listed in the spec §7.

- [ ] **Step 1: Create the three response DTOs**

`NotificationResponse.kt`:

```kotlin
package com.farmerxential.agri.modules.notifications.dto.response

import com.farmerxential.agri.contracts.notification.InboxSeverity
import com.farmerxential.agri.modules.notifications.domain.model.Notification
import java.time.OffsetDateTime
import java.util.UUID

/**
 * `tenantId` and `userId` are dropped: the caller's token decided both, so echoing them back says
 * nothing and widens what a leaked response reveals.
 */
data class NotificationResponse(
    val id: UUID?,
    val eventType: String,
    val severity: InboxSeverity,
    val title: String,
    val body: String,
    val link: String?,
    val read: Boolean,
    val readAt: OffsetDateTime?,
    val createdAt: OffsetDateTime
) {
    companion object {
        fun from(n: Notification) = NotificationResponse(
            id = n.id,
            eventType = n.eventType,
            severity = n.severity,
            title = n.title,
            body = n.body,
            link = n.link,
            // A derived boolean as well as the timestamp: the bell menu only ever asks "is this
            // unread", and `readAt != null` at three call sites is where inconsistencies start.
            read = n.readAt != null,
            readAt = n.readAt,
            createdAt = n.createdAt
        )
    }
}
```

`UnreadCountResponse.kt`:

```kotlin
package com.farmerxential.agri.modules.notifications.dto.response

/** An object rather than a bare number, so a later addition (per-severity counts) is not a breaking change. */
data class UnreadCountResponse(val count: Long)
```

`MarkedCountResponse.kt`:

```kotlin
package com.farmerxential.agri.modules.notifications.dto.response

data class MarkedCountResponse(val marked: Long)
```

- [ ] **Step 2: Create the API interface**

```kotlin
package com.farmerxential.agri.modules.notifications.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.modules.notifications.dto.response.MarkedCountResponse
import com.farmerxential.agri.modules.notifications.dto.response.NotificationResponse
import com.farmerxential.agri.modules.notifications.dto.response.UnreadCountResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.web.bind.annotation.*
import java.util.UUID

/**
 * The caller's own inbox.
 *
 * Deliberately NOT behind a @PreAuthorize permission. Every authenticated user has an inbox, and
 * gating it on a permission no role currently grants would 403 everybody — the trap Authz
 * documents for the session endpoints. Authentication is enforced by SecurityConfig's
 * anyExchange().authenticated(), and ownership by the user id on every query.
 */
@Tag(name = "Notifications", description = "The signed-in user's notification inbox")
@RequestMapping("/notifications")
interface NotificationApi {

    @Operation(summary = "List the caller's notifications, newest first")
    @GetMapping
    suspend fun list(
        user: CurrentUser,
        @RequestParam(defaultValue = "false") unreadOnly: Boolean,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "20") limit: Int
    ): ApiResponse<PagedResponse<NotificationResponse>>

    @Operation(summary = "How many unread notifications the caller has")
    @GetMapping("/unread-count")
    suspend fun unreadCount(user: CurrentUser): ApiResponse<UnreadCountResponse>

    @Operation(summary = "Mark one notification read")
    @PatchMapping("/{id}/read")
    suspend fun markRead(user: CurrentUser, @PathVariable id: UUID): ApiResponse<NotificationResponse>

    @Operation(summary = "Mark every unread notification read")
    @PatchMapping("/read-all")
    suspend fun markAllRead(user: CurrentUser): ApiResponse<MarkedCountResponse>

    @Operation(summary = "Dismiss a notification")
    @DeleteMapping("/{id}")
    suspend fun dismiss(user: CurrentUser, @PathVariable id: UUID): ApiResponse<Nothing>
}
```

**Note on the WebSocket path:** `SecurityConfig` maps `pathMatchers("/", "/notifications").authenticated()` for the WebSocket handshake. That is the *WebSocket* endpoint. This REST resource is under the app's base path (`spring.webflux.base-path: /api/v1`), so the full paths are `/api/v1/notifications*` and there is no collision. **Verify this before finishing the task** by starting the app and confirming `GET /api/v1/notifications` reaches the controller rather than the WebSocket handler. If it does collide, rename this resource's mapping to `/inbox` and record why in a comment.

- [ ] **Step 3: Create the controller**

```kotlin
package com.farmerxential.agri.modules.notifications.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.modules.notifications.controller.NotificationApi
import com.farmerxential.agri.modules.notifications.domain.usecase.NotificationService
import com.farmerxential.agri.modules.notifications.dto.response.MarkedCountResponse
import com.farmerxential.agri.modules.notifications.dto.response.NotificationResponse
import com.farmerxential.agri.modules.notifications.dto.response.UnreadCountResponse
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
class NotificationController(
    private val service: NotificationService
) : NotificationApi {

    override suspend fun list(
        user: CurrentUser,
        @RequestParam(defaultValue = "false") unreadOnly: Boolean,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "20") limit: Int
    ): ApiResponse<PagedResponse<NotificationResponse>> {
        val result = service.list(user.userId, unreadOnly, page, limit)
        return ApiResponse(
            message = "Notifications retrieved",
            data = PagedResponse(
                data = result.data.map(NotificationResponse::from),
                page = result.page,
                limit = result.limit,
                total = result.total
            )
        )
    }

    override suspend fun unreadCount(user: CurrentUser): ApiResponse<UnreadCountResponse> =
        ApiResponse(message = "Unread count retrieved", data = UnreadCountResponse(service.unreadCount(user.userId)))

    override suspend fun markRead(user: CurrentUser, @PathVariable id: UUID): ApiResponse<NotificationResponse> =
        ApiResponse(message = "Notification marked read", data = NotificationResponse.from(service.markRead(user.userId, id)))

    override suspend fun markAllRead(user: CurrentUser): ApiResponse<MarkedCountResponse> =
        ApiResponse(message = "All notifications marked read", data = MarkedCountResponse(service.markAllRead(user.userId)))

    override suspend fun dismiss(user: CurrentUser, @PathVariable id: UUID): ApiResponse<Nothing> {
        service.dismiss(user.userId, id)
        return ApiResponse(message = "Notification dismissed", data = null)
    }
}
```

- [ ] **Step 4: Compile and run the architecture rules**

```bash
java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*ArchitectureRulesTest*' -q
```
Expected: PASS. If it reports a new `notifications -> <feature>` edge, an import is reaching into another feature module — route it through `contracts` or `platform` instead of adding a baseline entry.

- [ ] **Step 5: Verify the route resolves against the running app**

```bash
java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:bootRun &
# wait for startup, then:
curl -s -o /dev/null -w '%{http_code}\n' http://localhost:8080/api/v1/notifications
```
Expected: `401` (authenticated route, no token supplied) — **not** `404`, which would mean the mapping never registered, and not a WebSocket upgrade error, which would mean it collided with the handshake path.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/kotlin/com/farmerxential/agri/modules/notifications/
git commit -m "feat(notifications): the inbox REST resource

Not behind a @PreAuthorize permission: everyone has an inbox, and gating it on a
permission no role grants would 403 every user on the day it ships — the trap
Authz already documents for the session endpoints. Authentication comes from
SecurityConfig's anyExchange().authenticated(), ownership from the user id on
every query.

DELETE returns the ApiResponse envelope rather than a bare 204 because the
frontend's response interceptor reads .message off every non-GET reply."
```

---

## Task 7: Retention

**Files:**
- Create: `app/src/main/kotlin/com/farmerxential/agri/modules/notifications/domain/usecase/NotificationRetentionJob.kt`
- Test: `app/src/test/kotlin/com/farmerxential/agri/notifications/NotificationRetentionJobTest.kt`

**Interfaces:**
- Consumes: `NotificationRepositoryPort.purgeOlderThan(cutoff: OffsetDateTime): Long` (Task 4).
- Produces: `NotificationRetentionJob.purge()`.

- [ ] **Step 1: Write the failing test**

```kotlin
package com.farmerxential.agri.notifications

import com.farmerxential.agri.modules.notifications.domain.port.NotificationRepositoryPort
import com.farmerxential.agri.modules.notifications.domain.usecase.NotificationRetentionJob
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.slot
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit

class NotificationRetentionJobTest {

    private val repository: NotificationRepositoryPort = mockk()

    @Test
    fun `purges at the ninety day boundary and no earlier`() {
        val cutoff = slot<OffsetDateTime>()
        coEvery { repository.purgeOlderThan(capture(cutoff)) } returns 4

        NotificationRetentionJob(repository).purge()

        val daysBack = ChronoUnit.DAYS.between(cutoff.captured, OffsetDateTime.now())
        assertTrue(daysBack in 89..90, "cutoff should be ~90 days ago, was $daysBack days")
    }
}
```

- [ ] **Step 2: Run it to verify it fails**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*NotificationRetentionJobTest*' -q`
Expected: compilation failure — `NotificationRetentionJob` does not exist.

- [ ] **Step 3: Implement the job**

```kotlin
package com.farmerxential.agri.modules.notifications.domain.usecase

import com.farmerxential.agri.core.security.TenantContext
import com.farmerxential.agri.modules.notifications.domain.port.NotificationRepositoryPort
import kotlinx.coroutines.runBlocking
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.OffsetDateTime

/**
 * Ninety days, read or unread.
 *
 * Unread rows are purged too, deliberately. Keeping them forever means an abandoned account
 * accumulates rows nothing ever reclaims, and nobody is going to act on a ninety-day-old
 * notification they never opened.
 *
 * Runs under platform scope because finding old rows means reading across every tenant — the same
 * reason NotificationOutboxSweeper and MediaCleanupJob do.
 */
@Component
class NotificationRetentionJob(
    private val repository: NotificationRepositoryPort
) {
    private val logger = LoggerFactory.getLogger(NotificationRetentionJob::class.java)

    @Scheduled(cron = "\${notifications.inbox-retention-cron:0 45 3 * * *}")
    fun purge() {
        runBlocking {
            runCatching {
                TenantContext.withPlatformScope {
                    val removed = repository.purgeOlderThan(OffsetDateTime.now().minusDays(RETENTION_DAYS))
                    if (removed > 0) logger.info("Notification inbox purge: {} row(s) removed", removed)
                }
            }.onFailure { logger.error("Notification inbox purge failed: ${it.message}", it) }
        }
    }

    private companion object {
        const val RETENTION_DAYS = 90L
    }
}
```

- [ ] **Step 4: Run the test**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*NotificationRetentionJobTest*' -q`
Expected: PASS, 1 test.

- [ ] **Step 5: Confirm the purge is not silently blocked by RLS**

No extra migration is needed — V39 already carries `OR app_platform_scope()` on both arms of its
policy (Task 1). This step is the check that it works, because a purge blocked by RLS is
indistinguishable from a purge with nothing to do.

```bash
psql -d postgres -c "DROP DATABASE IF EXISTS v39_scope_check;" -c "CREATE DATABASE v39_scope_check;"
psql -q -d v39_scope_check \
  -c "CREATE TABLE tenants (id uuid PRIMARY KEY);" \
  -c "CREATE TABLE users (id uuid PRIMARY KEY, tenant_id uuid REFERENCES tenants(id));" \
  -c "CREATE FUNCTION app_current_tenant() RETURNS uuid LANGUAGE sql STABLE AS \$\$ SELECT nullif(current_setting('app.tenant_id', true), '')::uuid \$\$;" \
  -c "CREATE FUNCTION app_platform_scope() RETURNS boolean LANGUAGE sql STABLE AS \$\$ SELECT coalesce(current_setting('app.platform_scope', true), '') = 'on' \$\$;"
psql -q -d v39_scope_check -f app/src/main/resources/db/migration/V39__notification_inbox.sql
psql -d v39_scope_check <<'SQL'
CREATE ROLE rls_probe;
GRANT ALL ON notifications, tenants, users TO rls_probe;
INSERT INTO tenants (id) VALUES ('11111111-1111-1111-1111-111111111111');
INSERT INTO users (id, tenant_id) VALUES ('22222222-2222-2222-2222-222222222222','11111111-1111-1111-1111-111111111111');
SET app.tenant_id = '11111111-1111-1111-1111-111111111111';
INSERT INTO notifications (id, tenant_id, user_id, event_type, severity, title, body, created_at, dedupe_key)
VALUES (gen_random_uuid(),'11111111-1111-1111-1111-111111111111','22222222-2222-2222-2222-222222222222',
        'Test','info','t','b', now() - interval '100 days','old1');
SET ROLE rls_probe;
-- With no tenant and no platform scope: invisible, as intended.
SET app.tenant_id = '';
SELECT 'no scope', count(*) FROM notifications;
-- Under platform scope: the sweeper can see it.
SET app.platform_scope = 'on';
SELECT 'platform scope', count(*) FROM notifications;
SQL
psql -d postgres -c "DROP DATABASE v39_scope_check;"
```

Expected: `no scope | 0` and `platform scope | 1`. A `1` on the first line means the policy is not
being enforced for this role and the test proves nothing; a `0` on the second means the retention
job will never delete anything.

- [ ] **Step 6: Commit**

```bash
java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test -q
git add app/src/main/kotlin/com/farmerxential/agri/modules/notifications/ app/src/test/kotlin/com/farmerxential/agri/notifications/NotificationRetentionJobTest.kt
git commit -m "feat(notifications): purge inbox rows after ninety days

Unread rows go too. Keeping them forever means an abandoned account accumulates
rows nothing reclaims, and nobody acts on a ninety-day-old notification they
never opened.

Runs under platform scope for the same reason the outbox sweeper and media
cleanup do: finding old rows means reading across every tenant."
```

---

## Task 8: Teach `NotificationEvent` about the inbox

**Files:**
- Modify: `platform/src/main/kotlin/com/farmerxential/agri/core/notifications/NotificationEvent.kt`
- Modify: `platform/src/main/kotlin/com/farmerxential/agri/core/notifications/UserInvited.kt`
- Modify: `platform/src/main/kotlin/com/farmerxential/agri/core/notifications/PasswordResetRequested.kt`
- Create: `platform/src/main/kotlin/com/farmerxential/agri/core/notifications/FarmerPendingReview.kt`
- Create: `platform/src/main/kotlin/com/farmerxential/agri/core/notifications/HighRiskFarmerDetected.kt`
- Test: `app/src/test/kotlin/com/farmerxential/agri/notifications/NotificationEventInboxTest.kt`

**Interfaces:**
- Consumes: `InboxSeverity` (Task 2).
- Produces: `NotificationEvent` gains `writesToInbox: Boolean`, `severity: InboxSeverity`, `inboxTitle: String`, `inboxBody: String`, `inboxLink: String?`, `inboxAudienceRoles: List<String>`.

- [ ] **Step 1: Write the failing test**

```kotlin
package com.farmerxential.agri.notifications

import com.farmerxential.agri.contracts.notification.InboxSeverity
import com.farmerxential.agri.core.notifications.FarmerPendingReview
import com.farmerxential.agri.core.notifications.HighRiskFarmerDetected
import com.farmerxential.agri.core.notifications.PasswordResetRequested
import com.farmerxential.agri.core.notifications.UserInvited
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class NotificationEventInboxTest {

    private val tenantId = UUID.randomUUID()
    private val farmerId = UUID.randomUUID()

    @Test
    fun `an invite never lands in an inbox because the recipient has no account yet`() {
        val event = UserInvited(
            tenantId = tenantId, userId = UUID.randomUUID(), firstName = "Ada",
            activationToken = "tok", expiresAt = Instant.now().plusSeconds(3600),
            organizationName = "Acme"
        )
        assertFalse(event.writesToInbox)
    }

    @Test
    fun `a password reset never lands in an inbox either`() {
        val event = PasswordResetRequested(
            tenantId = tenantId, userId = UUID.randomUUID(), firstName = "Ada",
            resetToken = "tok", expiresAt = Instant.now().plusSeconds(3600)
        )
        assertFalse(event.writesToInbox)
    }

    @Test
    fun `a pending farmer review is a warning aimed at reviewers and deep-links to the farmer`() {
        val event = FarmerPendingReview(tenantId = tenantId, farmerId = farmerId, farmerName = "Ada Obi")

        assertTrue(event.writesToInbox)
        assertEquals(InboxSeverity.WARNING, event.severity)
        assertEquals(listOf("ADMIN", "SUPER_ADMIN", "OWNER"), event.inboxAudienceRoles)
        assertTrue(event.inboxBody.contains("Ada Obi"))
        assertEquals("/dashboard/admin/reviews?farmerId=$farmerId", event.inboxLink)
    }

    @Test
    fun `a high risk farmer is critical and goes to the whole tenant`() {
        val event = HighRiskFarmerDetected(
            tenantId = tenantId, farmerId = farmerId, riskScore = 82.5,
            dominantHazard = "drought", recommendedAction = "irrigate"
        )

        assertTrue(event.writesToInbox)
        assertEquals(InboxSeverity.CRITICAL, event.severity)
        assertTrue(event.inboxAudienceRoles.isEmpty(), "empty audience means everyone in the tenant")
        assertTrue(event.inboxBody.contains("82"))
    }

    @Test
    fun `a high risk farmer with no name still reads as a sentence`() {
        // HighRiskFarmerDetectedEvent carries no farmer name, so the producer passes none.
        val event = HighRiskFarmerDetected(tenantId = tenantId, farmerId = farmerId, riskScore = 82.5)

        assertTrue(event.inboxBody.startsWith("A farmer"))
    }

    @Test
    fun `dedupe keys are stable for the same logical event`() {
        val a = FarmerPendingReview(tenantId = tenantId, farmerId = farmerId, farmerName = "Ada Obi")
        val b = FarmerPendingReview(tenantId = tenantId, farmerId = farmerId, farmerName = "Ada Obi")
        assertEquals(a.dedupeKey, b.dedupeKey)
    }
}
```

- [ ] **Step 2: Run it to verify it fails**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*NotificationEventInboxTest*' -q`
Expected: compilation failure — the two new events and the new members do not exist.

- [ ] **Step 3: Extend the sealed interface**

Replace the body of `platform/.../core/notifications/NotificationEvent.kt`:

```kotlin
package com.farmerxential.agri.core.notifications

import com.farmerxential.agri.contracts.notification.InboxSeverity
import java.util.UUID

sealed interface NotificationEvent {
    val tenantId: UUID

    /** Stable per logical notification. Becomes the outbox UNIQUE key — see the outbox service. */
    val dedupeKey: String

    /**
     * Whether this event leaves a row in the in-app inbox.
     *
     * False for UserInvited and PasswordResetRequested: their recipient has not activated an
     * account yet, so there is no inbox for the row to sit in and nobody who could ever read it.
     */
    val writesToInbox: Boolean get() = false

    /**
     * Declared per event rather than derived from the type on the client, so adding an event
     * cannot silently render as `info` in a frontend that has not shipped yet.
     */
    val severity: InboxSeverity get() = InboxSeverity.INFO

    /** One line. The bell menu shows this in bold. */
    val inboxTitle: String get() = ""

    /** A sentence. Shown under the title, clamped to two lines. */
    val inboxBody: String get() = ""

    /** Where clicking it goes. Null when there is nowhere useful to send someone. */
    val inboxLink: String? get() = null

    /**
     * Who receives an inbox row. EMPTY means every user in the tenant — the same convention
     * NotificationPayload.audienceRoles already uses for the socket.
     */
    val inboxAudienceRoles: List<String> get() = emptyList()
}

/**
 * Advisory notifications honour the tenant_settings toggles. Transactional ones never do.
 *
 * This is a rule, not a default. A tenant admin who unchecks "SMS alerts" must not thereby break
 * account activation for their whole organisation — the toggle is about advisory noise, and
 * treating it as a global mute would lock people out with no error anywhere.
 */
val NotificationEvent.isTransactional: Boolean
    get() = this is UserInvited || this is PasswordResetRequested
```

- [ ] **Step 4: Create `FarmerPendingReview`**

```kotlin
package com.farmerxential.agri.core.notifications

import com.farmerxential.agri.contracts.notification.InboxSeverity
import java.util.UUID

/**
 * A farmer registered and needs verifying. Inbox and socket only — never email or SMS: this is
 * routine queue work for whoever is on shift, not something worth a message out of band.
 */
data class FarmerPendingReview(
    override val tenantId: UUID,
    val farmerId: UUID,
    val farmerName: String,
    override val dedupeKey: String = "farmer-pending-review:$farmerId"
) : NotificationEvent {
    override val writesToInbox: Boolean get() = true
    override val severity: InboxSeverity get() = InboxSeverity.WARNING
    override val inboxTitle: String get() = "Farmer pending review"
    override val inboxBody: String get() = "$farmerName was registered and needs verification."
    override val inboxLink: String get() = "/dashboard/admin/reviews?farmerId=$farmerId"

    /** Reviewers only. An extension worker must not see another user's pending-review queue. */
    override val inboxAudienceRoles: List<String> get() = listOf("ADMIN", "SUPER_ADMIN", "OWNER")
}
```

- [ ] **Step 5: Create `HighRiskFarmerDetected`**

```kotlin
package com.farmerxential.agri.core.notifications

import com.farmerxential.agri.contracts.notification.InboxSeverity
import java.util.UUID

/**
 * A farmer crossed the vulnerability threshold. Goes to everyone in the tenant: an extension
 * worker in the field is exactly who should hear this, not only the admins.
 */
data class HighRiskFarmerDetected(
    override val tenantId: UUID,
    val farmerId: UUID,
    val riskScore: Double,
    val dominantHazard: String? = null,
    val recommendedAction: String? = null,
    /**
     * Nullable because the producing event does not carry it: `core.events.HighRiskFarmerDetectedEvent`
     * has farmerId, tenantId, riskScore, dominantHazard and recommendedAction, and no name. Looking
     * one up in the listener is possible — it already holds a FarmerRepositoryPort — but it costs a
     * query per alert to replace a word the deep link makes redundant.
     */
    val farmerName: String? = null,
    override val dedupeKey: String = "high-risk-farmer:$farmerId:${riskScore.toInt()}"
) : NotificationEvent {
    override val writesToInbox: Boolean get() = true
    override val severity: InboxSeverity get() = InboxSeverity.CRITICAL
    override val inboxTitle: String get() = "High risk farmer detected"
    override val inboxBody: String
        get() = "${farmerName ?: "A farmer"} crossed the vulnerability threshold at ${riskScore.toInt()}%" +
            (dominantHazard?.let { " — dominant hazard: $it." } ?: ".")
    override val inboxLink: String get() = "/dashboard/farmers?id=$farmerId"
    override val inboxAudienceRoles: List<String> get() = emptyList()
}
```

**On the dedupe key:** it includes the truncated risk score on purpose. The same farmer crossing the threshold again at a materially different score is new information worth telling somebody; the same farmer re-scored at the same integer percentage is the same notification and must not appear twice.

- [ ] **Step 6: Run the test**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*NotificationEventInboxTest*' -q`
Expected: PASS, 6 tests.

- [ ] **Step 7: Commit**

```bash
git add platform/src/main/kotlin/com/farmerxential/agri/core/notifications/ app/src/test/kotlin/com/farmerxential/agri/notifications/NotificationEventInboxTest.kt
git commit -m "feat(notifications): events declare their own inbox presentation

Severity, title, body, link and audience live on the event rather than being
derived from the event type by the client. A client-side mapping needs an else
branch, and that branch renders every future event as a grey 'info' line until
the frontend ships again.

UserInvited and PasswordResetRequested write no inbox row: their recipient has
not activated an account yet, so there is no inbox to write to."
```

---

## Task 9: The dispatcher writes to the inbox

**Files:**
- Modify: `platform/src/main/kotlin/com/farmerxential/agri/core/notifications/NotificationDispatcher.kt`
- Test: `app/src/test/kotlin/com/farmerxential/agri/notifications/NotificationDispatcherInboxTest.kt`

**Interfaces:**
- Consumes: `NotificationInboxWriter.write` (Task 2), `UserDirectory.findByRolesInTenant` (Task 3), the event members (Task 8).
- Produces: dispatcher behaviour — resolves the audience, writes one `InboxEntry` per recipient, then continues to the existing outbox path unchanged.

- [ ] **Step 1: Write the failing test**

```kotlin
package com.farmerxential.agri.notifications

import com.farmerxential.agri.contracts.identity.UserBrief
import com.farmerxential.agri.contracts.identity.UserDirectory
import com.farmerxential.agri.contracts.notification.InboxEntry
import com.farmerxential.agri.contracts.notification.NotificationInboxWriter
import com.farmerxential.agri.core.notifications.FarmerPendingReview
import com.farmerxential.agri.core.notifications.NotificationDispatcher
import com.farmerxential.agri.core.notifications.UserInvited
import com.fasterxml.jackson.databind.ObjectMapper
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

/**
 * NotificationDispatcher's constructor is (users, tenants, templates, repository, outboxService,
 * objectMapper, inbox). Only the inbox behaviour is asserted here; the outbox collaborators are
 * relaxed mocks because the outbox path has its own coverage.
 */
class NotificationDispatcherInboxTest {

    private val tenantId = UUID.randomUUID()
    private val farmerId = UUID.randomUUID()

    private fun brief(name: String) = UserBrief(
        id = UUID.randomUUID(), firstName = name, lastName = "X",
        email = "$name@example.test", phone = null
    )

    @Test
    fun `an audience of three produces three inbox entries from one event`() = runTest {
        val users: UserDirectory = mockk()
        val inbox: NotificationInboxWriter = mockk()
        val event = FarmerPendingReview(tenantId = tenantId, farmerId = farmerId, farmerName = "Ada Obi")

        coEvery { users.findByRolesInTenant(tenantId, event.inboxAudienceRoles) } returns
            listOf(brief("a"), brief("b"), brief("c"))
        val written = slot<List<InboxEntry>>()
        coEvery { inbox.write(capture(written)) } returns 3

        val dispatcher = NotificationDispatcher(
            users = users,
            tenants = mockk(relaxed = true),
            templates = mockk(relaxed = true),
            repository = mockk(relaxed = true),
            outboxService = mockk(relaxed = true),
            objectMapper = ObjectMapper(),
            inbox = inbox
        )

        dispatcher.dispatch(event)

        assertEquals(3, written.captured.size)
        assertTrue(written.captured.all { it.tenantId == tenantId })
        assertTrue(written.captured.all { it.dedupeKey == event.dedupeKey })
        // Every entry addresses a different person.
        assertEquals(3, written.captured.map { it.userId }.distinct().size)
    }

    @Test
    fun `an event that does not write to the inbox never calls the writer`() = runTest {
        val users: UserDirectory = mockk(relaxed = true)
        val inbox: NotificationInboxWriter = mockk()   // NOT relaxed: any call fails the test
        val dispatcher = NotificationDispatcher(
            users = users,
            tenants = mockk(relaxed = true),
            templates = mockk(relaxed = true),
            repository = mockk(relaxed = true),
            outboxService = mockk(relaxed = true),
            objectMapper = ObjectMapper(),
            inbox = inbox
        )

        dispatcher.dispatch(
            UserInvited(
                tenantId = tenantId, userId = UUID.randomUUID(), firstName = "Ada",
                activationToken = "tok", expiresAt = Instant.now().plusSeconds(3600),
                organizationName = "Acme"
            )
        )

        coVerify(exactly = 0) { inbox.write(any()) }
    }
}
```

- [ ] **Step 2: Run it to verify it fails**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*NotificationDispatcherInboxTest*' -q`
Expected: compilation failure — the dispatcher does not take a `NotificationInboxWriter`.

- [ ] **Step 3: Add the inbox sink to the dispatcher**

In `NotificationDispatcher`, add `private val inbox: NotificationInboxWriter` to the constructor, and call a new private method at the very top of `dispatch`, before the existing channel work:

```kotlin
    suspend fun dispatch(event: NotificationEvent) {
        // Inbox first, and deliberately not inside the outbox's retry machinery. The outbox exists
        // for external providers that fail transiently; this is a local INSERT into the same
        // database as the row the notification is about. It either commits or it does not.
        writeInbox(event)

        // ... existing body unchanged from here ...
    }

    /**
     * Fan out to the audience. Resolved ONCE, here, so the recipient list is frozen at dispatch —
     * a later role change must not retroactively add or remove somebody's history.
     */
    private suspend fun writeInbox(event: NotificationEvent) {
        if (!event.writesToInbox) return

        val recipients = runCatching { users.findByRolesInTenant(event.tenantId, event.inboxAudienceRoles) }
            .getOrElse {
                logger.error("Could not resolve inbox audience for {}: {}", event.dedupeKey, it.message)
                return
            }

        if (recipients.isEmpty()) {
            logger.warn("No inbox recipients for {} (roles={})", event.dedupeKey, event.inboxAudienceRoles)
            return
        }

        val entries = recipients.map { person ->
            InboxEntry(
                tenantId = event.tenantId,
                userId = person.id,
                eventType = event::class.simpleName ?: "Unknown",
                severity = event.severity,
                title = event.inboxTitle,
                body = event.inboxBody,
                link = event.inboxLink,
                dedupeKey = event.dedupeKey
            )
        }

        // Never let the inbox take down delivery: an invite that reaches somebody's email but not
        // their bell menu is a far better outcome than one that reaches neither.
        runCatching { inbox.write(entries) }
            .onSuccess { logger.debug("Inbox: {} of {} entries written for {}", it, entries.size, event.dedupeKey) }
            .onFailure { logger.error("Inbox write failed for {}: {}", event.dedupeKey, it.message, it) }
    }
```

Add the imports `com.farmerxential.agri.contracts.notification.InboxEntry` and
`com.farmerxential.agri.contracts.notification.NotificationInboxWriter`.

- [ ] **Step 4: Run the test**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*NotificationDispatcherInboxTest*' -q`
Expected: PASS, 2 tests.

- [ ] **Step 5: Run the whole suite**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test -q`
Expected: no failures. The existing `UsersServiceImpl` invite flow constructs a dispatcher through Spring, so a missing bean shows up here.

- [ ] **Step 6: Commit**

```bash
git add platform/src/main/kotlin/com/farmerxential/agri/core/notifications/NotificationDispatcher.kt app/src/test/kotlin/com/farmerxential/agri/notifications/NotificationDispatcherInboxTest.kt
git commit -m "feat(notifications): the dispatcher writes the inbox

The audience is resolved once, here, so the recipient list is frozen at dispatch.
A role change afterwards must not retroactively add or remove somebody's history.

The inbox write cannot take down delivery: an invite that reaches an inbox but
not the bell menu is a far better outcome than one that reaches neither. Failures
are logged, not thrown."
```

---

## Task 10: Route the two existing events through the dispatcher

**Files:**
- Modify: `app/src/main/kotlin/com/farmerxential/agri/modules/machinelearning/domain/usecase/PredictionEventListener.kt:156-188`
- Test: `app/src/test/kotlin/com/farmerxential/agri/notifications/PredictionEventListenerInboxTest.kt`

**Interfaces:**
- Consumes: `NotificationDispatcher.dispatch` (Task 9), `FarmerPendingReview` / `HighRiskFarmerDetected` (Task 8).
- Produces: nothing later tasks depend on. This is the last task in phase 1.

- [ ] **Step 1: Write the failing test**

```kotlin
package com.farmerxential.agri.notifications

import com.farmerxential.agri.core.notifications.FarmerPendingReview
import com.farmerxential.agri.core.events.FarmerPendingReviewEvent
import com.farmerxential.agri.core.notifications.NotificationDispatcher
import com.farmerxential.agri.infra.websocket.RealtimeNotificationPublisher
import com.farmerxential.agri.modules.machinelearning.domain.usecase.PredictionEventListener
import com.fasterxml.jackson.databind.ObjectMapper
import kotlinx.coroutines.runBlocking
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.UUID

/**
 * The socket keeps working AND a row is written. Both, not either — the socket is the accelerator
 * and the inbox is the record.
 */
class PredictionEventListenerInboxTest {

    @Test
    fun `a pending review both broadcasts and dispatches`() {
        val publisher: RealtimeNotificationPublisher = mockk(relaxed = true)
        val dispatcher: NotificationDispatcher = mockk(relaxed = true)
        val farmerId = UUID.randomUUID()
        val tenantId = UUID.randomUUID()

        val listener = PredictionEventListener(
            notificationPublisher = publisher,
            predictionRepository = mockk(relaxed = true),
            farmerRepository = mockk(relaxed = true),
            objectMapper = ObjectMapper(),
            notificationDispatcher = dispatcher
        )

        // core.events.FarmerPendingReviewEvent(farmerId, tenantId, farmerName) — all Strings.
        runBlocking {
            listener.handleFarmerPendingReview(
                FarmerPendingReviewEvent(
                    farmerId = farmerId.toString(),
                    tenantId = tenantId.toString(),
                    farmerName = "Ada Obi"
                )
            )
        }

        verify { publisher.broadcastStatus(any()) }
        val dispatched = slot<FarmerPendingReview>()
        coVerify { dispatcher.dispatch(capture(dispatched)) }
        assertEquals(farmerId, dispatched.captured.farmerId)
        assertEquals(tenantId, dispatched.captured.tenantId)
    }
}
```

- [ ] **Step 2: Run it to verify it fails**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*PredictionEventListenerInboxTest*' -q`
Expected: compilation failure — the listener does not take a `NotificationDispatcher`.

- [ ] **Step 3: Dispatch alongside the existing broadcasts**

Add `private val notificationDispatcher: NotificationDispatcher` to `PredictionEventListener`'s constructor. In `handleFarmerPendingReview`, keep the existing `broadcastStatus` call exactly as it is and add after it:

Change the two handlers from `fun` to `suspend fun`. This is not a workaround — it is the pattern
already in this file: `handlePredictionStarted` is declared `suspend fun` and wraps its body in
`TenantContext.withTenant(event.tenantId) { ... }`. Spring's `@EventListener` supports suspend
functions here, so no `CoroutineScope(...).launch` is needed and none should be added.

`TenantContext.withTenant` takes the tenant as a **String**, and `FarmerPendingReviewEvent` already
carries `tenantId: String` — so it passes straight through with no conversion.

```kotlin
    @EventListener
    suspend fun handleFarmerPendingReview(event: FarmerPendingReviewEvent) {
        logger.info("[REVIEW] Farmer pending review: Farmer=${event.farmerId} (${event.farmerName}), Tenant=${event.tenantId}")

        // Targeted to reviewer roles via audienceRoles — the socket layer only delivers it to
        // admins/owners, so extension workers never receive another user's pending-review alert.
        notificationPublisher.broadcastStatus(
            NotificationPayload(
                status = "FARMER_PENDING_REVIEW",
                jobId = event.farmerId,
                tenantId = event.tenantId,
                taskType = "FARMER_REVIEW",
                result = mapOf("farmerId" to event.farmerId, "farmerName" to event.farmerName),
                audienceRoles = listOf("ADMIN", "SUPER_ADMIN", "OWNER")
            )
        )

        // The socket reaches whoever is connected right now; the row is what makes the
        // notification exist for anybody who was not. Both, not either.
        //
        // withTenant is what puts app.tenant_id on the connection the insert acquires. Without it
        // RLS refuses the write and the row silently never appears — the failure mode that looks
        // exactly like "nothing happened".
        val tenantUuid = event.tenantId.toUuidOrNull()
        val farmerUuid = event.farmerId.toUuidOrNull()
        if (tenantUuid == null || farmerUuid == null) {
            logger.warn("Skipping inbox dispatch: unparseable ids tenant=${event.tenantId} farmer=${event.farmerId}")
            return
        }
        runCatching {
            TenantContext.withTenant(event.tenantId) {
                notificationDispatcher.dispatch(
                    FarmerPendingReview(
                        tenantId = tenantUuid,
                        farmerId = farmerUuid,
                        farmerName = event.farmerName
                    )
                )
            }
        }.onFailure { logger.error("Inbox dispatch failed for pending review ${event.farmerId}", it) }
    }
```

Then the same shape in `handleHighRiskFarmerDetected`, keeping its existing `broadcastStatus` call
unchanged and adding:

```kotlin
        val tenantUuid = event.tenantId.toUuidOrNull()
        val farmerUuid = event.farmerId.toUuidOrNull()
        if (tenantUuid == null || farmerUuid == null) {
            logger.warn("Skipping inbox dispatch: unparseable ids tenant=${event.tenantId} farmer=${event.farmerId}")
            return
        }
        runCatching {
            TenantContext.withTenant(event.tenantId) {
                notificationDispatcher.dispatch(
                    HighRiskFarmerDetected(
                        tenantId = tenantUuid,
                        farmerId = farmerUuid,
                        riskScore = event.riskScore,
                        dominantHazard = event.dominantHazard,
                        recommendedAction = event.recommendedAction
                        // no farmerName: HighRiskFarmerDetectedEvent does not carry one, and the
                        // body reads "A farmer crossed..." rather than paying a query for a word
                        // the deep link makes redundant.
                    )
                )
            }
        }.onFailure { logger.error("Inbox dispatch failed for high-risk farmer ${event.farmerId}", it) }
```

`toUuidOrNull()` is already a private extension at the bottom of this file — reuse it, do not add a second one.

Add the imports: `com.farmerxential.agri.core.security.TenantContext` (if not already present),
`com.farmerxential.agri.core.notifications.NotificationDispatcher`,
`com.farmerxential.agri.core.notifications.FarmerPendingReview`, and
`com.farmerxential.agri.core.notifications.HighRiskFarmerDetected`.

- [ ] **Step 4: Run the test**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests '*PredictionEventListenerInboxTest*' -q`
Expected: PASS.

- [ ] **Step 5: Prove a row actually lands, end to end**

Unit tests mock the repository, so nothing so far proves an insert survives RLS. Start the app against the local database, trigger a farmer registration that produces a pending review, then:

```bash
psql -d agrotech -qtAc "SELECT event_type, severity, title, user_id FROM notifications ORDER BY created_at DESC LIMIT 5;"
```
Expected: one row per reviewer in that tenant. **An empty result means the tenant context did not reach the connection** — RLS refused the write and the failure was swallowed by the `runCatching`. Check the application log for the dispatch error before assuming it worked.

- [ ] **Step 6: Full suite, architecture rules, and commit**

```bash
java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test -q
git add app/src/main/kotlin/com/farmerxential/agri/modules/machinelearning/ app/src/test/kotlin/com/farmerxential/agri/notifications/PredictionEventListenerInboxTest.kt
git commit -m "feat(notifications): pending review and high risk survive a closed tab

Both events kept their socket broadcast and gained a dispatch. The socket
reaches whoever is connected at that instant; the row is what makes the
notification exist for anybody who was not.

The dispatch runs on its own coroutine with an explicit tenant context. Without
it the insert has no app.tenant_id on the connection, RLS refuses it, and the
row silently never appears."
```

---

## Verification checklist for the whole phase

- [ ] `:app:test` green, and the count is **at least 149 + the new tests** — a lower total means something was deleted rather than added.
- [ ] `ArchitectureRulesTest` passes with **no new baseline entries**. Adding one is a design failure, not a fix.
- [ ] V39 (and V40 if Task 7 needed it) run cleanly on a throwaway database, twice.
- [ ] A real row exists in `notifications` after a real pending-review event — Task 10 Step 5.
- [ ] `GET /api/v1/notifications` returns 401 unauthenticated, not 404.
- [ ] The `agrotech` database was only ever read, never migrated.

## Spec coverage note: `publishToUser` is deferred to phase 3

Spec §5 gives `RealtimeNotificationPublisher` a `publishToUser(userId, …)` method. **No task here
builds it**, deliberately: phase 1 has no consumer for it. The socket keeps carrying the existing
tenant-and-role-filtered broadcasts, and the popover in phase 3 refetches on any socket message
rather than reading the pushed row, so per-user push buys nothing until there is a client that
needs it. Build it in phase 3 alongside the frontend, or not at all if refetch-on-signal proves
sufficient.

If you disagree and want it now, it is one predicate in `AppNotificationWebSocketHandler` beside
the existing tenant and audience filters, plus one method on the publisher interface.

## What phase 1 deliberately does not do

Nothing a user can see changes. The bell menu still shows its three hardcoded notifications, because the frontend is phase 3. If that is not acceptable, reorder so that phase 3 follows immediately — but do not fold it into these tasks, because the response shapes above are proposals until the REST resource is actually running.
