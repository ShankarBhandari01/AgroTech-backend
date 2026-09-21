package com.farmerxential.agri.migration

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * The shape the activity-log migrations are supposed to produce.
 *
 * Asserted against a real Postgres because the things that can go wrong here are invisible in the
 * SQL: a row-security policy that was not recreated, a foreign key that changed its delete rule, a
 * partition that does not exist for the month rows are about to be written into.
 */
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
                while (rs.next()) actual[rs.getString(1)] = rs.getString(2) to rs.getString(3)
            }

            expected.forEach { (column, type) ->
                assertThat(actual).describedAs("column %s", column).containsKey(column)
                assertThat(actual[column]?.first).describedAs("%s type", column).isEqualTo(type)
                // Nullable deliberately: every existing row predates these columns, and a NOT NULL
                // would fail the migration on live data.
                assertThat(actual[column]?.second).describedAs("%s nullability", column).isEqualTo("YES")
            }
        }
    }

    @Test
    fun `the table is range partitioned`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val partstrat = connection.createStatement().executeQuery(
                """
                SELECT partstrat FROM pg_partitioned_table
                 WHERE partrelid = 'user_activity_logs'::regclass
                """.trimIndent(),
            ).use { it.next(); it.getString(1) }

            assertThat(partstrat).isEqualTo("r")
        }
    }

    @Test
    fun `row level security is enabled, forced, and the tenant isolation policy exists`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val policyCount = connection.createStatement().executeQuery(
                """
                SELECT count(*) FROM pg_policies
                 WHERE tablename = 'user_activity_logs'
                   AND policyname = 'user_activity_logs_tenant_isolation'
                """.trimIndent(),
            ).use { it.next(); it.getInt(1) }
            assertThat(policyCount).isEqualTo(1)

            val forced = connection.createStatement().executeQuery(
                "SELECT relforcerowsecurity FROM pg_class WHERE oid = 'user_activity_logs'::regclass",
            ).use { it.next(); it.getBoolean(1) }
            assertThat(forced).isTrue()
        }
    }

    @Test
    fun `both foreign keys survive with their original delete rules`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val deleteRules = mutableMapOf<String, String>()
            connection.createStatement().executeQuery(
                """
                SELECT conname, confdeltype FROM pg_constraint
                 WHERE conrelid = 'user_activity_logs'::regclass AND contype = 'f'
                """.trimIndent(),
            ).use { rs -> while (rs.next()) deleteRules[rs.getString(1)] = rs.getString(2) }

            // 'c' = cascade: deleting a tenant deletes its log rows.
            assertThat(deleteRules["user_activity_logs_tenant_id_tenants_id_fk"]).isEqualTo("c")
            // 'n' = set null: deleting a user must not delete the record of what they did.
            assertThat(deleteRules["user_activity_logs_user_id_users_id_fk"]).isEqualTo("n")
        }
    }

    @Test
    fun `a row inserts and reads back, proving partition routing works`() {
        val marker = UUID.randomUUID().toString()

        MigrationTestSupport.withMigratedDatabase { connection ->
            connection.prepareStatement(
                "INSERT INTO user_activity_logs (action, resource, resource_id) VALUES (?, ?, ?)",
            ).use { statement ->
                statement.setString(1, "LOGIN")
                statement.setString(2, "auth")
                statement.setString(3, marker)
                statement.executeUpdate()
            }

            val count = connection.prepareStatement(
                "SELECT count(*) FROM user_activity_logs WHERE resource_id = ?",
            ).use { statement ->
                statement.setString(1, marker)
                statement.executeQuery().use { it.next(); it.getInt(1) }
            }

            assertThat(count).isEqualTo(1)
        }
    }

    @Test
    fun `the current month's partition exists`() {
        val expectedName = "user_activity_logs_" + DateTimeFormatter.ofPattern("yyyy_MM").format(LocalDate.now())

        MigrationTestSupport.withMigratedDatabase { connection ->
            val exists = connection.createStatement().executeQuery(
                "SELECT to_regclass('public.$expectedName') IS NOT NULL",
            ).use { it.next(); it.getBoolean(1) }

            assertThat(exists).describedAs("partition %s", expectedName).isTrue()
        }
    }

    @Test
    fun `cross-tenant isolation actually holds`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            fun insertTenant(label: String): String {
                val suffix = UUID.randomUUID().toString().take(6).uppercase()
                return connection.prepareStatement(
                    "INSERT INTO tenants (name, slug, code) VALUES (?, ?, ?) RETURNING id",
                ).use { statement ->
                    statement.setString(1, "Isolation Test $label $suffix")
                    statement.setString(2, "isolation-test-${label.lowercase()}-$suffix")
                    statement.setString(3, suffix)
                    statement.executeQuery().use { it.next(); it.getString(1) }
                }
            }

            val tenantA = insertTenant("A")
            val tenantB = insertTenant("B")

            listOf(tenantA, tenantB).forEach { tenantId ->
                connection.prepareStatement(
                    "INSERT INTO user_activity_logs (tenant_id, action, resource) VALUES (?::uuid, 'LOGIN', 'auth')",
                ).use { statement ->
                    statement.setString(1, tenantId)
                    statement.executeUpdate()
                }
            }

            // A role that is neither a superuser nor the table owner — the only way this policy's
            // WITH CHECK / USING clauses are actually exercised rather than bypassed. `postgres`,
            // which the rest of this test class connects as, bypasses row security unconditionally.
            connection.createStatement().use { it.execute("DROP ROLE IF EXISTS activity_log_isolation_probe") }
            connection.createStatement().use { it.execute("CREATE ROLE activity_log_isolation_probe NOSUPERUSER NOBYPASSRLS") }
            connection.createStatement().use { it.execute("GRANT USAGE ON SCHEMA public TO activity_log_isolation_probe") }
            connection.createStatement().use { it.execute("GRANT SELECT, INSERT ON user_activity_logs TO activity_log_isolation_probe") }

            connection.createStatement().use { it.execute("SET ROLE activity_log_isolation_probe") }
            connection.prepareStatement("SELECT set_config('app.tenant_id', ?, false)").use { statement ->
                statement.setString(1, tenantA)
                statement.executeQuery().use { it.next() }
            }

            val visibleTenants = mutableListOf<String>()
            var ownTenantInsertSucceeded = false
            var crossTenantInsertRejected = false
            try {
                connection.prepareStatement(
                    "SELECT tenant_id FROM user_activity_logs WHERE tenant_id = ANY (?::uuid[])",
                ).use { statement ->
                    statement.setArray(1, connection.createArrayOf("text", arrayOf(tenantA, tenantB)))
                    statement.executeQuery().use { rs -> while (rs.next()) visibleTenants += rs.getString(1) }
                }

                // WITH CHECK's other half: an insert under the session's own tenant must succeed...
                connection.prepareStatement(
                    "INSERT INTO user_activity_logs (tenant_id, action, resource) VALUES (?::uuid, 'LOGIN', 'probe-own')",
                ).use { statement ->
                    statement.setString(1, tenantA)
                    statement.executeUpdate()
                }
                ownTenantInsertSucceeded = true

                // ...and one carrying a DIFFERENT tenant's id must be rejected by the database, not
                // merely never attempted by well-behaved application code. Proves WITH CHECK is
                // actually load-bearing: `WITH CHECK (true)` would let this through silently.
                try {
                    connection.prepareStatement(
                        "INSERT INTO user_activity_logs (tenant_id, action, resource) VALUES (?::uuid, 'LOGIN', 'probe-cross')",
                    ).use { statement ->
                        statement.setString(1, tenantB)
                        statement.executeUpdate()
                    }
                } catch (e: java.sql.SQLException) {
                    crossTenantInsertRejected = true
                }
            } finally {
                connection.createStatement().use { it.execute("RESET ROLE") }
            }

            assertThat(visibleTenants).containsExactly(tenantA)
            assertThat(ownTenantInsertSucceeded).describedAs("insert carrying the session's own tenant").isTrue()
            assertThat(crossTenantInsertRejected).describedAs("insert carrying a different tenant's id").isTrue()
        }
    }

    @Test
    fun `agri_app owns the parent table and every partition`() {
        MigrationTestSupport.withMigratedDatabase { connection ->
            val parentOwner = connection.createStatement().executeQuery(
                """
                SELECT r.rolname FROM pg_class c
                  JOIN pg_roles r ON r.oid = c.relowner
                 WHERE c.oid = 'user_activity_logs'::regclass
                """.trimIndent(),
            ).use { it.next(); it.getString(1) }
            assertThat(parentOwner).isEqualTo("agri_app")

            // A partition the app does not own can be attached by nobody and dropped by nobody —
            // the loop that transfers ownership in V43 is the part most likely to silently miss one.
            val partitionOwners = mutableMapOf<String, String>()
            connection.createStatement().executeQuery(
                """
                SELECT c.relname, r.rolname
                  FROM pg_class c
                  JOIN pg_inherits i ON i.inhrelid = c.oid
                  JOIN pg_class p ON p.oid = i.inhparent
                  JOIN pg_roles r ON r.oid = c.relowner
                 WHERE p.relname = 'user_activity_logs'
                """.trimIndent(),
            ).use { rs -> while (rs.next()) partitionOwners[rs.getString(1)] = rs.getString(2) }

            assertThat(partitionOwners).isNotEmpty()
            partitionOwners.forEach { (partition, owner) ->
                assertThat(owner).describedAs("owner of partition %s", partition).isEqualTo("agri_app")
            }
        }
    }
}
