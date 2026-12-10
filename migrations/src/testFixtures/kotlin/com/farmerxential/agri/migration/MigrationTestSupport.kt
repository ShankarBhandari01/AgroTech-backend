package com.farmerxential.agri.migration

import io.r2dbc.spi.ConnectionFactories
import io.r2dbc.spi.ConnectionFactory
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.springframework.r2dbc.core.DatabaseClient
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException

/**
 * Applies the migrations under test to a copy of the production schema, and hands back a connection.
 *
 * ## Why this is not simply "run Flyway against an empty database"
 *
 * It cannot be. There is no `V1__` migration: the base schema was created by Nest/Drizzle before
 * the Kotlin cutover, and `db/migration` holds only the additions made since. Pointed at an empty
 * database, Flyway fails on `V3__authenticate_user_function.sql` with `relation "users" does not
 * exist`, because nothing in the repository ever creates `users`.
 *
 * So the starting point is a captured copy of the real schema — [BASELINE_FIXTURE] — including the
 * rows of `flyway_schema_history`. Flyway therefore begins where production begins and applies only
 * the migrations being tested, against the exact schema they will meet when deployed. That is a
 * closer test than replaying thirty-six migrations would have been.
 *
 * A side effect worth knowing: because the fixture carries production's recorded checksums, a
 * migration file edited after it was applied will fail validation here. That is a feature. It is
 * the only thing in this repository that would notice.
 *
 * ## Regenerating the fixture
 *
 * When the production schema moves, recapture both parts:
 *
 *     gcloud compute ssh lalishank --zone europe-west2-a --command \
 *       "sudo bash -c 'set -a; . /opt/agri/.env; set +a; docker exec -e PGPASSWORD=\$DB_PASSWORD \
 *        agri-postgres-1 pg_dump -U \$DB_USER -d \$DB_NAME --schema-only --no-owner --no-privileges'"
 *
 *     ...same, with: --data-only --table=flyway_schema_history --no-owner --column-inserts
 *
 * Strip `\restrict`/`\unrestrict` (psql meta-commands that PostgreSQL 17's pg_dump emits and JDBC
 * cannot execute) and concatenate. Structure only — no application rows, no personal data.
 *
 * ## The database this uses
 *
 * A throwaway database, created and dropped around the run, on whatever Postgres the developer has:
 *
 *     docker compose up -d postgres
 *
 * Never the working `agrotech` database — these migrations rewrite a table, and doing that to
 * somebody's development data because they ran the test suite would be indefensible.
 *
 * With no server reachable the tests **skip** rather than fail, so the suite still runs on a machine
 * without a database. That is a deliberate trade with a real cost: continuous integration must run
 * these with a database, or they pass by never executing. Override the server with
 * `MIGRATION_TEST_JDBC_URL`.
 */
object MigrationTestSupport {

    private const val DEFAULT_ADMIN_URL = "jdbc:postgresql://localhost:5432/postgres"
    private const val USER = "postgres"
    private const val PASSWORD = "postgrespassword"

    /** Named for what it is, so nobody mistakes it for something worth keeping. */
    private const val SCRATCH_DATABASE = "migration_verification_scratch"

    private const val BASELINE_FIXTURE = "/db/baseline_schema.sql"

    private val adminUrl: String get() = System.getenv("MIGRATION_TEST_JDBC_URL") ?: DEFAULT_ADMIN_URL

    private val scratchUrl: String get() = adminUrl.substringBeforeLast('/') + "/" + SCRATCH_DATABASE

    private val reachable: Boolean by lazy {
        try {
            DriverManager.getConnection(adminUrl, USER, PASSWORD).use { true }
        } catch (e: SQLException) {
            false
        }
    }

    private val migrated: Boolean by lazy {
        if (!reachable) return@lazy false

        DriverManager.getConnection(adminUrl, USER, PASSWORD).use { admin ->
            admin.createStatement().use { statement ->
                // Dropped first rather than created-if-absent: a database left behind by an
                // interrupted run would otherwise be migrated on top of, and the next run would
                // assert against a schema the previous one built.
                statement.execute("DROP DATABASE IF EXISTS $SCRATCH_DATABASE")
                statement.execute("CREATE DATABASE $SCRATCH_DATABASE")
            }
        }

        val baseline = requireNotNull(javaClass.getResourceAsStream(BASELINE_FIXTURE)) {
            "Missing $BASELINE_FIXTURE — see this class's documentation for how to regenerate it."
        }.bufferedReader().readText()

        DriverManager.getConnection(scratchUrl, USER, PASSWORD).use { connection ->
            // One simple query carrying the whole file. The server parses it, so dollar-quoted
            // function bodies containing semicolons survive intact — splitting on ';' here would
            // tear them apart.
            connection.createStatement().use { it.execute(baseline) }

            // The fixture is captured with --no-owner --no-privileges (see this class's
            // documentation), so it carries no role objects. agri_app's own creation (V31) is
            // already recorded as applied in the fixture's flyway_schema_history and therefore never
            // replayed here — so without this, agri_app does not exist on a fresh scratch database,
            // even though it always exists by the time any migration runs in production. Migrations
            // that branch on agri_app existing (ownership transfers, grants) would silently take the
            // wrong branch and go untested. Roles are cluster-wide, not dropped with the scratch
            // database, so this must tolerate already existing — same guard V31 itself uses.
            connection.createStatement().use {
                it.execute(
                    """
                    DO $$
                    BEGIN
                        IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'agri_app') THEN
                            CREATE ROLE agri_app NOLOGIN;
                        END IF;
                    END
                    $$;
                    """.trimIndent(),
                )
            }
        }

        Flyway.configure()
            .dataSource(scratchUrl, USER, PASSWORD)
            // Mirrors application.yml. The fixture already carries a schema history, so these only
            // matter if the fixture is ever replaced with something that does not.
            .baselineOnMigrate(true)
            .baselineVersion("1")
            .locations("classpath:db/migration")
            .load()
            .migrate()

        true
    }

    fun <T> withMigratedDatabase(block: (Connection) -> T): T {
        assumeTrue(reachable, "No Postgres at $adminUrl — run `docker compose up -d postgres`. Skipping.")
        migrated
        return DriverManager.getConnection(scratchUrl, USER, PASSWORD).use(block)
    }

    /**
     * The same migrated scratch database as [withMigratedDatabase], but over r2dbc rather than JDBC
     * — for tests exercising application code that is itself written against
     * [org.springframework.r2dbc.core.DatabaseClient] (e.g. `FieldRetentionJob`), where a JDBC
     * `Connection` isn't the right shape to hand in.
     */
    fun r2dbcClient(): DatabaseClient = DatabaseClient.create(connectionFactory())

    /**
     * The same migrated scratch database as a [ConnectionFactory], for tests that need to build a
     * Spring Data repository over it rather than issue statements themselves.
     *
     * That is the only way to execute a `@Query` as the application will: the SQL text, the named
     * parameter binding, the codecs and the entity mapping are all Spring Data's doing, and a test
     * that re-issues the same SQL by hand asserts its own copy rather than the repository's.
     */
    fun connectionFactory(): ConnectionFactory {
        assumeTrue(reachable, "No Postgres at $adminUrl — run `docker compose up -d postgres`. Skipping.")
        migrated
        val hostAndPort = java.net.URI(adminUrl.removePrefix("jdbc:")).let { "${it.host}:${it.port}" }
        return ConnectionFactories.get("r2dbc:postgresql://$USER:$PASSWORD@$hostAndPort/$SCRATCH_DATABASE")
    }
}
