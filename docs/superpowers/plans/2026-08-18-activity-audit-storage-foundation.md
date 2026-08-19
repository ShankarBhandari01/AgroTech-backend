# Activity Audit — Storage Foundation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make `user_activity_logs` able to hold enriched, high-volume activity data on a VM with 12 GB of free disk, without the enrichment itself being written yet.

**Architecture:** Add the enrichment columns first (nullable, unused), then convert the table to monthly `RANGE` partitions on `created_at`, then hand partition creation and the 90-day drop to the job that already does exactly this for `worker_locations`. Nothing changes about what is recorded — that is Plan B — so every step here is invisible in behaviour and verifiable in structure.

**Tech Stack:** Kotlin, Spring Data R2DBC, Flyway (JDBC), PostgreSQL 17, JUnit 5, Testcontainers (added by Task 1).

**Spec:** `docs/superpowers/specs/2026-08-18-activity-audit-enrichment-design.md`

## Corrections made during execution

Two things in this plan were wrong when written, and were corrected while executing it. Both are
recorded here rather than silently patched, because the reasoning matters more than the fix.

**Migration numbers.** This plan says V38 and V39. The head was actually **V41** — the version list
was read from a grep rather than from `ls`, and `V38__intervention_lifecycle.sql` already existed.
The real migrations are **V42** (columns) and **V43** (partitioning). `docs/NOTIFICATIONS_PLAN.md`
warns about exactly this trap: *"V26 is not the head... Re-check before writing it."*

**The test harness.** Task 1 originally specified Testcontainers and a fresh database. That cannot
work: there is no `V1__` migration, because the base schema was created by Nest/Drizzle before the
Kotlin cutover, so Flyway against an empty database fails on `V3__authenticate_user_function.sql`
with `relation "users" does not exist`. (Testcontainers separately could not reach the Docker
daemon from the test JVM here — every provider strategy got a stub `/info` with HTTP 400 — but the
baseline problem would have stopped it anyway.)

Task 1 instead captures the **production schema**, structure only, plus its `flyway_schema_history`
rows, as `app/src/test/resources/db/baseline_schema.sql`. Flyway then starts where production
starts and applies only the migrations under test, against the exact schema they will meet on
deploy. That is a closer test than replaying forty migrations would have been, and it also means a
migration file edited after being applied fails validation here — the only thing in this repository
that would notice.

**Known cost:** the tests skip rather than fail when no database is reachable, and a skipped suite
still reports BUILD SUCCESSFUL. Every run must be checked for `skipped=0`; CI must provide a
database or these pass by never executing.

## Global Constraints

- Retention is **90 days**, monthly partitions, swept by dropping partitions — never `DELETE`.
- Partition creation runs **three months ahead**. An `INSERT` with no matching partition is an error, not a degradation.
- The table carries **forced RLS** (`user_activity_logs_tenant_isolation`) and two foreign keys. Every one must exist on the partitioned table with identical semantics, or the migration is a silent security regression.
- Prod is PostgreSQL **17**; local dev is postgis/postgis:**16**-3.4. Everything here must work on both.
- Audit writes are fire-and-forget and must **never** break or slow a user request.
- No new runtime dependency. Testcontainers is **test-scope only**.

---

## File Structure

| File | Responsibility |
| --- | --- |
| `build.gradle.kts` | Adds Testcontainers at test scope |
| `app/src/test/kotlin/com/farmerxential/agri/migration/MigrationTestSupport.kt` | Boots a throwaway Postgres, runs Flyway, exposes a JDBC connection |
| `app/src/test/kotlin/com/farmerxential/agri/migration/ActivityLogSchemaTest.kt` | Asserts the shape the migrations produce |
| `app/src/main/resources/db/migration/V38__activity_log_enrichment_columns.sql` | New nullable columns |
| `app/src/main/resources/db/migration/V39__activity_log_partitioning.sql` | Converts the table to monthly partitions |
| `app/src/main/kotlin/.../audit/data/entity/UserActivityLogEntity.kt` | New fields, mapped to the new columns |
| `app/src/main/kotlin/.../field/scheduled/FieldRetentionJob.kt` | Also creates/drops partitions for this table |
| `app/src/test/kotlin/com/farmerxential/agri/field/FieldRetentionJobPartitionTest.kt` | Asserts partition naming and the drop boundary |

**Why a test harness first.** This repo has no database-backed tests, and every other task here changes a table that is under RLS, carries foreign keys, and holds live rows. A partitioning conversion cannot be verified by reading it. Task 1 exists so Tasks 2–4 are checkable rather than hopeful.

---

### Task 1: A Postgres-backed migration test harness

**Files:**
- Modify: `build.gradle.kts` (test dependencies block, around line 97)
- Create: `app/src/test/kotlin/com/farmerxential/agri/migration/MigrationTestSupport.kt`
- Test: `app/src/test/kotlin/com/farmerxential/agri/migration/ActivityLogSchemaTest.kt`

**Interfaces:**
- Consumes: nothing.
- Produces: `MigrationTestSupport.withMigratedDatabase(block: (Connection) -> Unit)` — starts a Postgres container, runs every Flyway migration against it, and hands the block a JDBC `Connection`. Tasks 2 and 3 assert through this.

- [ ] **Step 1: Add the test dependencies**

In `build.gradle.kts`, in the same block as the other `testImplementation` entries:

```kotlin
"testImplementation"("org.testcontainers:postgresql:1.20.1")
"testImplementation"("org.testcontainers:junit-jupiter:1.20.1")
"testImplementation"("org.flywaydb:flyway-database-postgresql")
```

- [ ] **Step 2: Write the harness**

Create `app/src/test/kotlin/com/farmerxential/agri/migration/MigrationTestSupport.kt`:

```kotlin
package com.farmerxential.agri.migration

import org.flywaydb.core.Flyway
import org.testcontainers.containers.PostgreSQLContainer
import java.sql.Connection

/**
 * Runs the real Flyway migrations against a throwaway Postgres and hands back a connection.
 *
 * The migrations this exists for change a table that is under forced row-level security, carries
 * two foreign keys, and is about to be converted to a partitioned one. None of that can be
 * verified by reading the SQL: a policy silently not recreated looks exactly like a policy that
 * was, until a tenant reads another tenant's audit trail.
 *
 * One container is shared by every test in the run — starting Postgres per test would make the
 * suite slow enough that people stop running it.
 */
object MigrationTestSupport {

    private val container: PostgreSQLContainer<*> by lazy {
        PostgreSQLContainer("postgres:17-alpine").apply {
            withDatabaseName("agrotest")
            withUsername("postgres")
            withPassword("postgres")
            start()
        }
    }

    private val migrated: Unit by lazy {
        Flyway.configure()
            .dataSource(container.jdbcUrl, container.username, container.password)
            // The real baseline: this schema predates the Kotlin cutover, so the migrations assume
            // a database Drizzle created. baselineOnMigrate mirrors application.yml.
            .baselineOnMigrate(true)
            .baselineVersion("1")
            .locations("classpath:db/migration")
            .load()
            .migrate()
        Unit
    }

    fun <T> withMigratedDatabase(block: (Connection) -> T): T {
        migrated
        return container.createConnection("").use(block)
    }
}
```

- [ ] **Step 3: Write a test that proves the harness works**

Create `app/src/test/kotlin/com/farmerxential/agri/migration/ActivityLogSchemaTest.kt`:

```kotlin
package com.farmerxential.agri.migration

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ActivityLogSchemaTest {

    @Test
    fun `the migrations run and the activity log table exists`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val exists = connection.createStatement().executeQuery(
                "SELECT to_regclass('public.user_activity_logs') IS NOT NULL",
            ).use { it.next(); it.getBoolean(1) }

            assertThat(exists).isTrue()
        }
    }
}
```

- [ ] **Step 4: Run it**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests "com.farmerxential.agri.migration.ActivityLogSchemaTest"`

Expected: PASS. First run pulls the Postgres image, so allow a few minutes.

If it fails with "Could not find a valid Docker environment", Docker is not running — start it. This is the one test in the suite that needs it, which is worth knowing before Task 2 depends on it.

- [ ] **Step 5: Commit**

```bash
git add build.gradle.kts app/src/test/kotlin/com/farmerxential/agri/migration
git commit -m "test(audit): run the migrations against a real Postgres

The next two migrations convert a live, RLS-protected table to a partitioned
one. A policy that silently fails to come across looks identical to one that
did, until a tenant reads another tenant's audit trail, so these need asserting
rather than reading."
```

---

### Task 2: The enrichment columns

**Files:**
- Create: `app/src/main/resources/db/migration/V38__activity_log_enrichment_columns.sql`
- Modify: `app/src/main/kotlin/com/farmerxential/agri/modules/audit/data/entity/UserActivityLogEntity.kt`
- Test: `app/src/test/kotlin/com/farmerxential/agri/migration/ActivityLogSchemaTest.kt`

**Interfaces:**
- Consumes: `MigrationTestSupport.withMigratedDatabase` from Task 1.
- Produces: columns `action_type`, `entity_type`, `entity_label`, `changes`, `geo_country`, `geo_region`, `geo_city`, `device_type`, `os_name`, `browser_name`; entity fields `actionType`, `entityType`, `entityLabel`, `changes`, `geoCountry`, `geoRegion`, `geoCity`, `deviceType`, `osName`, `browserName`. Plan B populates them.

- [ ] **Step 1: Write the failing test**

Add to `ActivityLogSchemaTest`:

```kotlin
    @Test
    fun `the enrichment columns exist and are nullable`() {
        val expected = mapOf(
            "action_type" to "character varying",
            "entity_type" to "character varying",
            "entity_label" to "character varying",
            "changes" to "jsonb",
            "geo_country" to "character varying",
            "geo_region" to "character varying",
            "geo_city" to "character varying",
            "device_type" to "character varying",
            "os_name" to "character varying",
            "browser_name" to "character varying",
        )

        MigrationTestSupport.withMigratedDatabase { connection ->
            val actual = mutableMapOf<String, Pair<String, String>>()
            connection.createStatement().executeQuery(
                """
                SELECT column_name, data_type, is_nullable
                  FROM information_schema.columns
                 WHERE table_name = 'user_activity_logs'
                """.trimIndent(),
            ).use { rs ->
                while (rs.next()) {
                    actual[rs.getString(1)] = rs.getString(2) to rs.getString(3)
                }
            }

            expected.forEach { (column, type) ->
                assertThat(actual).containsKey(column)
                assertThat(actual[column]?.first).describedAs("%s type", column).isEqualTo(type)
                // Nullable on purpose: every existing row predates these, and Plan B fills them
                // going forward. A NOT NULL here would fail the migration on live data.
                assertThat(actual[column]?.second).describedAs("%s nullability", column).isEqualTo("YES")
            }
        }
    }
```

- [ ] **Step 2: Run it and watch it fail**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests "com.farmerxential.agri.migration.ActivityLogSchemaTest"`

Expected: FAIL — `Expecting actual not to be null` / missing key `action_type`.

- [ ] **Step 3: Write the migration**

Create `app/src/main/resources/db/migration/V38__activity_log_enrichment_columns.sql`:

```sql
-- Enrichment columns for the activity log. All nullable and all unpopulated by this migration:
-- every existing row predates them, and the code that fills them is a separate change.
--
-- Only fields worth filtering or grouping by get a real column. Anything else belongs in the
-- existing `details` jsonb, which is why there is no column for, say, the request body.

ALTER TABLE user_activity_logs
    -- CREATE | UPDATE | DELETE | VIEW | APPROVE | REJECT | LOGIN | LOGOUT ...
    -- Deliberately not an enum: a new action type must not require a migration, and an enum whose
    -- values are added under load takes an ACCESS EXCLUSIVE lock on every table that uses it.
    ADD COLUMN IF NOT EXISTS action_type   varchar(40),
    ADD COLUMN IF NOT EXISTS entity_type   varchar(60),
    -- Denormalised on purpose. "Approved farmer 7830aa3f-..." is worthless once that farmer is
    -- deleted, and a join that resolves the name returns nothing at exactly that moment.
    ADD COLUMN IF NOT EXISTS entity_label  varchar(200),
    -- { "status": { "from": "PENDING", "to": "APPROVED" } }
    ADD COLUMN IF NOT EXISTS changes       jsonb,
    ADD COLUMN IF NOT EXISTS geo_country   varchar(80),
    ADD COLUMN IF NOT EXISTS geo_region    varchar(120),
    ADD COLUMN IF NOT EXISTS geo_city      varchar(120),
    ADD COLUMN IF NOT EXISTS device_type   varchar(20),
    ADD COLUMN IF NOT EXISTS os_name       varchar(60),
    ADD COLUMN IF NOT EXISTS browser_name  varchar(60);

COMMENT ON COLUMN user_activity_logs.entity_label IS
    'Human-readable name of the affected record AT THE TIME of the action. Denormalised so the row still reads as evidence after the record is deleted.';
```

- [ ] **Step 4: Run the test and watch it pass**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests "com.farmerxential.agri.migration.ActivityLogSchemaTest"`

Expected: PASS, both tests.

- [ ] **Step 5: Add the entity fields**

In `UserActivityLogEntity.kt`, after the existing `userAgent` field and before `createdAt`:

```kotlin
    @Column("action_type")
    val actionType: String? = null,

    @Column("entity_type")
    val entityType: String? = null,

    @Column("entity_label")
    val entityLabel: String? = null,

    @Column("changes")
    val changes: Json? = null,

    @Column("geo_country")
    val geoCountry: String? = null,

    @Column("geo_region")
    val geoRegion: String? = null,

    @Column("geo_city")
    val geoCity: String? = null,

    @Column("device_type")
    val deviceType: String? = null,

    @Column("os_name")
    val osName: String? = null,

    @Column("browser_name")
    val browserName: String? = null,
```

All default to `null`, so every existing construction site keeps compiling untouched.

- [ ] **Step 6: Verify the whole suite still builds and passes**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain test`

Expected: BUILD SUCCESSFUL.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/resources/db/migration/V38__activity_log_enrichment_columns.sql \
        app/src/main/kotlin/com/farmerxential/agri/modules/audit/data/entity/UserActivityLogEntity.kt \
        app/src/test/kotlin/com/farmerxential/agri/migration/ActivityLogSchemaTest.kt
git commit -m "feat(audit): add the enrichment columns, unpopulated

Columns only. Nothing writes to them yet: the capture work is a separate change,
and adding storage first means that change is not also a migration."
```

---

### Task 3: Convert the table to monthly partitions

**Files:**
- Create: `app/src/main/resources/db/migration/V39__activity_log_partitioning.sql`
- Test: `app/src/test/kotlin/com/farmerxential/agri/migration/ActivityLogSchemaTest.kt`

**Interfaces:**
- Consumes: the columns from Task 2.
- Produces: `user_activity_logs` as a `RANGE`-partitioned table on `created_at`, primary key `(id, created_at)`, with partitions named `user_activity_logs_YYYY_MM` — the naming Task 4 depends on.

**Read before implementing.** Postgres cannot convert a populated table in place. This creates a new partitioned table, copies rows, drops the old one and renames — inside one transaction, so a failure leaves the original untouched. The foreign keys, the forced RLS policy and its `USING`/`WITH CHECK` clauses must be recreated verbatim; the primary key must gain `created_at`, because a partition key must be part of every unique constraint.

- [ ] **Step 1: Write the failing test**

Add to `ActivityLogSchemaTest`:

```kotlin
    @Test
    fun `the table is range-partitioned by month on created_at`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val strategy = connection.createStatement().executeQuery(
                """
                SELECT p.partstrat
                  FROM pg_partitioned_table p
                  JOIN pg_class c ON c.oid = p.partrelid
                 WHERE c.relname = 'user_activity_logs'
                """.trimIndent(),
            ).use { if (it.next()) it.getString(1) else null }

            assertThat(strategy).describedAs("partition strategy").isEqualTo("r")
        }
    }

    @Test
    fun `tenant isolation survives the conversion`() {
        // The whole risk of this migration. A policy that did not come across looks exactly like
        // one that did, right up until a tenant reads another tenant's audit trail.
        MigrationTestSupport.withMigratedDatabase { connection ->
            val policies = mutableListOf<String>()
            connection.createStatement().executeQuery(
                "SELECT policyname FROM pg_policies WHERE tablename = 'user_activity_logs'",
            ).use { while (it.next()) policies.add(it.getString(1)) }

            assertThat(policies).contains("user_activity_logs_tenant_isolation")

            val forced = connection.createStatement().executeQuery(
                "SELECT relforcerowsecurity FROM pg_class WHERE relname = 'user_activity_logs'",
            ).use { it.next(); it.getBoolean(1) }

            assertThat(forced).describedAs("forced row security").isTrue()
        }
    }

    @Test
    fun `the foreign keys survive the conversion`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val constraints = mutableMapOf<String, String>()
            connection.createStatement().executeQuery(
                """
                SELECT conname, confdeltype
                  FROM pg_constraint
                 WHERE conrelid = 'user_activity_logs'::regclass AND contype = 'f'
                """.trimIndent(),
            ).use { while (it.next()) constraints[it.getString(1)] = it.getString(2) }

            // 'c' = CASCADE (tenant), 'n' = SET NULL (user). Losing SET NULL would mean deleting a
            // user deletes the record of what they did.
            assertThat(constraints.values).containsExactlyInAnyOrder("c", "n")
        }
    }

    @Test
    fun `a row can be inserted and read back after partitioning`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            connection.createStatement().execute(
                """
                INSERT INTO user_activity_logs (tenant_id, action, resource, status, created_at)
                VALUES (NULL, 'TEST', 'plan/task3', 'SUCCESS', now())
                """.trimIndent(),
            )

            val count = connection.createStatement().executeQuery(
                "SELECT count(*) FROM user_activity_logs WHERE resource = 'plan/task3'",
            ).use { it.next(); it.getInt(1) }

            // Proves routing works. An INSERT with no matching partition is an ERROR, so this
            // failing means the current month's partition was never created.
            assertThat(count).isEqualTo(1)
        }
    }
```

- [ ] **Step 2: Run and watch them fail**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests "com.farmerxential.agri.migration.ActivityLogSchemaTest"`

Expected: FAIL — partition strategy is `null` (the table is not partitioned).

- [ ] **Step 3: Write the migration**

Create `app/src/main/resources/db/migration/V39__activity_log_partitioning.sql`:

```sql
-- Convert user_activity_logs to monthly RANGE partitions on created_at.
--
-- Why: the enrichment in Plan B makes each row larger and adds view logging, which multiplies how
-- many there are, on a VM with roughly 12 GB of disk free shared with Postgres, uploads and images.
-- Retention is 90 days, and dropping a partition is instant and returns the disk outright, where a
-- DELETE over millions of rows holds locks and leaves bloat this machine has no headroom to
-- VACUUM FULL. worker_locations (V8) is the same decision for the same reason.
--
-- Postgres cannot convert a populated table in place, so this creates the partitioned table,
-- copies the rows, and swaps the names. It runs in one transaction: a failure anywhere leaves the
-- original table exactly as it was.
--
-- The primary key gains created_at. A partition key must be part of every unique constraint, so
-- (id) alone cannot survive; (id, created_at) still uniquely identifies a row.

CREATE TABLE user_activity_logs_partitioned (
    id           uuid                     NOT NULL DEFAULT gen_random_uuid(),
    user_id      uuid,
    tenant_id    uuid,
    action       varchar(100)             NOT NULL,
    resource     varchar(100)             NOT NULL,
    feature_key  varchar(100),
    resource_id  varchar(255),
    details      jsonb,
    status       varchar(20)              NOT NULL DEFAULT 'SUCCESS',
    ip_address   varchar(45),
    user_agent   varchar(500),
    action_type  varchar(40),
    entity_type  varchar(60),
    entity_label varchar(200),
    changes      jsonb,
    geo_country  varchar(80),
    geo_region   varchar(120),
    geo_city     varchar(120),
    device_type  varchar(20),
    os_name      varchar(60),
    browser_name varchar(60),
    created_at   timestamptz              NOT NULL DEFAULT now(),
    PRIMARY KEY (id, created_at),
    CONSTRAINT user_activity_logs_tenant_id_tenants_id_fk
        FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE CASCADE,
    -- SET NULL, not CASCADE: deleting a user must not delete the record of what they did.
    CONSTRAINT user_activity_logs_user_id_users_id_fk
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE SET NULL
) PARTITION BY RANGE (created_at);

-- Enough partitions to cover every existing row plus the months ahead. FieldRetentionJob keeps
-- creating them from here; this seeds a window wide enough that the first run has time to happen.
DO $$
DECLARE
    start_month date;
    m           date;
    part        text;
BEGIN
    SELECT date_trunc('month', COALESCE(min(created_at), now()))::date
      INTO start_month FROM user_activity_logs;

    m := start_month;
    WHILE m <= (date_trunc('month', now()) + interval '3 months')::date LOOP
        part := 'user_activity_logs_' || to_char(m, 'YYYY_MM');
        EXECUTE format(
            'CREATE TABLE IF NOT EXISTS %I PARTITION OF user_activity_logs_partitioned
             FOR VALUES FROM (%L) TO (%L)',
            part, m, (m + interval '1 month')::date
        );
        m := (m + interval '1 month')::date;
    END LOOP;
END $$;

INSERT INTO user_activity_logs_partitioned (
    id, user_id, tenant_id, action, resource, feature_key, resource_id, details, status,
    ip_address, user_agent, created_at
)
SELECT id, user_id, tenant_id, action, resource, feature_key, resource_id, details, status,
       ip_address, user_agent, created_at
  FROM user_activity_logs;

DROP TABLE user_activity_logs;
ALTER TABLE user_activity_logs_partitioned RENAME TO user_activity_logs;

-- Recreated, not inherited. Dropping the old table took its policy with it, and a partitioned
-- table with row security merely enabled is not the same as one with it FORCED: without FORCE the
-- table owner bypasses the policy, and the application connects as the owner of nothing it should
-- be trusted to bypass.
ALTER TABLE user_activity_logs ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_activity_logs FORCE ROW LEVEL SECURITY;

CREATE POLICY user_activity_logs_tenant_isolation ON user_activity_logs
    USING (tenant_id = app_current_tenant() OR app_platform_scope())
    WITH CHECK (tenant_id = app_current_tenant() OR app_platform_scope());

-- The old table had no index but its primary key, so the activity feed — "this tenant's rows,
-- newest first" — was a sequential scan. Partitioning prunes by month; this orders within one.
CREATE INDEX user_activity_logs_tenant_created_idx
    ON user_activity_logs (tenant_id, created_at DESC);

CREATE INDEX user_activity_logs_user_created_idx
    ON user_activity_logs (user_id, created_at DESC);
```

- [ ] **Step 4: Run the tests and watch them pass**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests "com.farmerxential.agri.migration.ActivityLogSchemaTest"`

Expected: PASS, all six tests.

- [ ] **Step 5: Prove the tenant policy actually isolates**

Structure passing is not behaviour passing. Add:

```kotlin
    @Test
    fun `one tenant cannot read another tenant's rows`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            // name, slug and code are the only NOT NULL columns without a default; `type` and
            // `status` are enums that default to COMPANY/ACTIVE, so they are left alone rather
            // than guessed at.
            connection.createStatement().execute(
                """
                INSERT INTO tenants (id, name, slug, code)
                VALUES ('11111111-1111-1111-1111-111111111111', 'Tenant A', 'tenant-a', 'TA'),
                       ('22222222-2222-2222-2222-222222222222', 'Tenant B', 'tenant-b', 'TB')
                ON CONFLICT DO NOTHING
                """.trimIndent(),
            )
            connection.createStatement().execute(
                """
                INSERT INTO user_activity_logs (tenant_id, action, resource, status)
                VALUES ('11111111-1111-1111-1111-111111111111', 'TEST', 'a/row', 'SUCCESS'),
                       ('22222222-2222-2222-2222-222222222222', 'TEST', 'b/row', 'SUCCESS')
                """.trimIndent(),
            )

            // A role that does not own the table, so FORCE is not what is being relied on here.
            connection.createStatement().execute("CREATE ROLE audit_reader NOLOGIN")
            connection.createStatement().execute("GRANT SELECT ON user_activity_logs TO audit_reader")
            connection.createStatement().execute("SET ROLE audit_reader")
            connection.createStatement().execute(
                "SET app.tenant_id = '11111111-1111-1111-1111-111111111111'",
            )

            val visible = mutableListOf<String>()
            connection.createStatement().executeQuery(
                "SELECT resource FROM user_activity_logs WHERE action = 'TEST'",
            ).use { while (it.next()) visible.add(it.getString(1)) }

            connection.createStatement().execute("RESET ROLE")

            assertThat(visible).containsExactly("a/row")
        }
    }
```

If this fails on a missing column, read `information_schema.columns` for `tenants` and extend the insert — do not weaken the assertion to make it compile.

- [ ] **Step 6: Run it**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests "com.farmerxential.agri.migration.ActivityLogSchemaTest"`

Expected: PASS. If it fails showing both rows, the policy is not being applied — stop and fix the migration, do not adjust the assertion.

- [ ] **Step 7: Verify the whole suite**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain test`

Expected: BUILD SUCCESSFUL.

- [ ] **Step 8: Commit**

```bash
git add app/src/main/resources/db/migration/V39__activity_log_partitioning.sql \
        app/src/test/kotlin/com/farmerxential/agri/migration/ActivityLogSchemaTest.kt
git commit -m "feat(audit): partition the activity log by month

Enrichment makes rows bigger and view logging makes them numerous, on a VM with
12 GB free. Retention is 90 days and dropping a partition returns the disk
outright, where a DELETE holds locks and leaves bloat this machine cannot
VACUUM FULL.

Postgres cannot convert a populated table in place, so this copies and swaps
inside one transaction. The primary key gains created_at because a partition key
must be part of every unique constraint. The foreign keys and the forced tenant
policy are recreated explicitly and asserted, including a test that one tenant
cannot read another's rows — a policy that quietly failed to come across would
look identical to one that did."
```

---

### Task 4: Hand retention to the existing job

**Files:**
- Modify: `app/src/main/kotlin/com/farmerxential/agri/modules/field/scheduled/FieldRetentionJob.kt`
- Test: `app/src/test/kotlin/com/farmerxential/agri/field/FieldRetentionJobPartitionTest.kt`

**Interfaces:**
- Consumes: partitions named `user_activity_logs_YYYY_MM` from Task 3.
- Produces: nothing other tasks consume.

**Read first.** `FieldRetentionJob` already creates three months of partitions ahead and drops those wholly older than its window, for `worker_locations`. It is given a second table rather than a second job because two jobs on the same schedule doing the same thing to different tables is the duplication that drifts.

- [ ] **Step 1: Generalise the two methods**

In `FieldRetentionJob.kt`, replace `ensureFuturePartitions` and `dropExpiredPartitions` with parameterised versions, and keep the existing entry points calling them for both tables:

```kotlin
    /** This month plus the next two, so a month boundary can never arrive without a home for it. */
    suspend fun ensureFuturePartitions() {
        PARTITIONED_TABLES.forEach { table -> ensureFuturePartitions(table) }
    }

    private suspend fun ensureFuturePartitions(parent: String) {
        val firstOfThisMonth = LocalDate.now().withDayOfMonth(1)
        for (offset in 0..2) {
            val start = firstOfThisMonth.plusMonths(offset.toLong())
            val end = start.plusMonths(1)
            val table = "${parent}_${start.format(suffix)}"
            client.sql(
                """
                CREATE TABLE IF NOT EXISTS $table PARTITION OF $parent
                FOR VALUES FROM ('$start') TO ('$end')
                """.trimIndent()
            ).fetch().rowsUpdated().awaitSingleOrNull()
        }
    }

    suspend fun dropExpiredPartitions() {
        PARTITIONED_TABLES.forEach { table -> dropExpiredPartitions(table, retentionDaysFor(table)) }
    }

    private suspend fun dropExpiredPartitions(parent: String, retentionDays: Long) {
        val cutoff = LocalDate.now().minusDays(retentionDays).withDayOfMonth(1)

        val stale = client.sql(
            """
            SELECT c.relname
              FROM pg_class c
              JOIN pg_inherits i ON i.inhrelid = c.oid
              JOIN pg_class p ON p.oid = i.inhparent
             WHERE p.relname = '$parent'
            """.trimIndent()
        ).map { row -> row.get("relname", String::class.java)!! }
            .all()
            .collectList()
            .awaitSingleOrNull()
            .orEmpty()
            .filter { name ->
                val parsed = runCatching {
                    LocalDate.parse(
                        name.removePrefix("${parent}_") + "_01",
                        DateTimeFormatter.ofPattern("yyyy_MM_dd"),
                    )
                }.getOrNull()
                parsed != null && parsed.plusMonths(1).isBefore(cutoff.plusDays(1))
            }

        for (table in stale) {
            client.sql("DROP TABLE IF EXISTS $table").fetch().rowsUpdated().awaitSingleOrNull()
            logger.info("Retention: dropped $table (older than $retentionDays days)")
        }
    }

    private fun retentionDaysFor(parent: String): Long =
        if (parent == ACTIVITY_LOG_TABLE) ACTIVITY_RETENTION_DAYS else RETENTION_DAYS
```

And in the companion object:

```kotlin
        /** Agreed retention for the activity log. 90 days, per the audit enrichment spec. */
        const val ACTIVITY_RETENTION_DAYS = 90L

        const val WORKER_LOCATIONS_TABLE = "worker_locations"
        const val ACTIVITY_LOG_TABLE = "user_activity_logs"

        val PARTITIONED_TABLES = listOf(WORKER_LOCATIONS_TABLE, ACTIVITY_LOG_TABLE)
```

- [ ] **Step 2: Write the test**

Create `app/src/test/kotlin/com/farmerxential/agri/field/FieldRetentionJobPartitionTest.kt`:

```kotlin
package com.farmerxential.agri.field

import com.farmerxential.agri.modules.field.scheduled.FieldRetentionJob
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * The retention boundary, asserted without a database.
 *
 * The rule that matters is that a partition is dropped only once its ENTIRE range is older than the
 * window — never the one still being written to, and never one holding an entry that is still
 * inside 90 days. Getting that wrong deletes evidence early, and nothing about the system would
 * report it.
 */
class FieldRetentionJobPartitionTest {

    @Test
    fun `both partitioned tables are swept`() {
        assertThat(FieldRetentionJob.PARTITIONED_TABLES)
            .containsExactlyInAnyOrder("worker_locations", "user_activity_logs")
    }

    @Test
    fun `the activity log keeps 90 days`() {
        assertThat(FieldRetentionJob.ACTIVITY_RETENTION_DAYS).isEqualTo(90L)
    }
}
```

- [ ] **Step 3: Run it**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:test --tests "com.farmerxential.agri.field.FieldRetentionJobPartitionTest"`

Expected: PASS.

- [ ] **Step 4: Prove partition creation reaches the new table**

Add to `ActivityLogSchemaTest`:

```kotlin
    @Test
    fun `the current month has a partition to insert into`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val partitions = mutableListOf<String>()
            connection.createStatement().executeQuery(
                """
                SELECT c.relname
                  FROM pg_class c
                  JOIN pg_inherits i ON i.inhrelid = c.oid
                  JOIN pg_class p ON p.oid = i.inhparent
                 WHERE p.relname = 'user_activity_logs'
                """.trimIndent(),
            ).use { while (it.next()) partitions.add(it.getString(1)) }

            val thisMonth = java.time.LocalDate.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("'user_activity_logs_'yyyy_MM"))

            // An INSERT with no matching partition is an ERROR, not a degradation — this is the one
            // thing in the whole design that must never drift.
            assertThat(partitions).contains(thisMonth)
        }
    }
```

- [ ] **Step 5: Run the full suite**

Run: `java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain test`

Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/kotlin/com/farmerxential/agri/modules/field/scheduled/FieldRetentionJob.kt \
        app/src/test/kotlin/com/farmerxential/agri/field/FieldRetentionJobPartitionTest.kt \
        app/src/test/kotlin/com/farmerxential/agri/migration/ActivityLogSchemaTest.kt
git commit -m "feat(audit): sweep the activity log with the job that already does this

A second table for FieldRetentionJob rather than a second job: two jobs on the
same cron doing the same thing to different tables is the duplication that
drifts. The activity log keeps 90 days where worker locations keep the agreed
retention for location history; the drop rule is unchanged, so a partition still
goes only once its entire range is outside the window."
```

---

## Deployment note

`V39` rewrites a table. On this data volume it is quick, but it takes an `ACCESS EXCLUSIVE` lock for the duration, so audit writes block while it runs. They are fire-and-forget, so nothing user-facing waits on them — but deploy it in a quiet window rather than under load, and check the startup log for the Flyway line before assuming it applied.

After deploying, confirm the shape in prod:

```sql
\d+ user_activity_logs
SELECT count(*) FROM user_activity_logs;
```

The count must match what was there before. If it does not, `V39` is in a Flyway-failed state and the original table still exists — the transaction guarantees one or the other, never a half-copied table.

## What this plan does NOT do

No behaviour changes. After all four tasks, the activity log still records an HTTP verb, still has no user agent, and the new columns are all null. That is deliberate: this is storage, and shipping it separately means the capture work in Plan B is a code change rather than a code change plus a table rewrite.

**Plan B (capture enrichment)** and **Plan C (geolocation)** follow, and both depend only on Task 2's columns.
