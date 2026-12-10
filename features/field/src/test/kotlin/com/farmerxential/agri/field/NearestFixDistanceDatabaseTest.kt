package com.farmerxential.agri.field

import com.farmerxential.agri.migration.MigrationTestSupport
import com.farmerxential.agri.modules.field.data.WorkerLocationQueryRepositoryImpl
import kotlinx.coroutines.runBlocking
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

/**
 * Every test here declares `: Unit` explicitly. With an expression body, Kotlin infers the return
 * type from the last expression — and JUnit silently DOES NOT RUN a @Test that returns a value.
 * `assertThat(x).isNull()` returns void so it ran; `.isBetween(..)` returns an assert object, and
 * the most important test here was quietly never executed until the -i log showed the warning.
 *
 * The PostGIS replacement for the haversine fold that used to live in `WorkerTrailAdapter`.
 *
 * Worth a database test rather than a unit test: the whole point of the change is that Postgres
 * computes the minimum, so mocking the client would assert nothing. The numbers below are chosen so
 * a longitude/latitude swap in ST_MakePoint fails the assertion rather than merely shifting it.
 */
class NearestFixDistanceDatabaseTest {

    private val repository = WorkerLocationQueryRepositoryImpl(MigrationTestSupport.r2dbcClient())

    private val tenantId = UUID.randomUUID()
    private val userId = UUID.randomUUID()

    /** Inside the 2026_09 partition V25 ships, so no partition has to be created here. */
    private val recordedAt: OffsetDateTime = OffsetDateTime.of(2026, 9, 15, 12, 0, 0, 0, ZoneOffset.UTC)
    private val from: OffsetDateTime = recordedAt.minusHours(6)
    private val to: OffsetDateTime = recordedAt.plusHours(6)

    private fun seedFix(lat: Double, lng: Double, at: OffsetDateTime) {
        MigrationTestSupport.withMigratedDatabase { connection ->
            connection.createStatement().execute(
                """
                INSERT INTO worker_locations
                    (tenant_id, user_id, shift_id, latitude, longitude, recorded_at)
                VALUES ('$tenantId', '$userId', '${UUID.randomUUID()}', $lat, $lng, '$at')
                ON CONFLICT (user_id, recorded_at) DO NOTHING
                """
            )
        }
    }

    @Test
    fun `an empty window yields null rather than an error`(): Unit = runBlocking {
        val distance = repository.nearestFixDistanceMeters(
            tenantId = UUID.randomUUID(),
            userId = UUID.randomUUID(),
            from = from,
            to = to,
            lat = 6.5244,
            lng = 3.3792,
        )

        // MIN over no rows is a single NULL row; the query has to turn that into no row at all,
        // because Reactor cannot carry a null through .one().
        assertThat(distance).isNull()
    }

    @Test
    fun `the nearest of several fixes is the one returned`(): Unit = runBlocking {
        // ~1.1km, ~11km and ~111km from the query point: one degree of latitude is ~111km, so these
        // are far enough apart that no rounding argument can reorder them.
        seedFix(lat = 6.5344, lng = 3.3792, at = recordedAt)
        seedFix(lat = 6.6244, lng = 3.3792, at = recordedAt.plusMinutes(1))
        seedFix(lat = 7.5244, lng = 3.3792, at = recordedAt.plusMinutes(2))

        val distance = repository.nearestFixDistanceMeters(
            tenantId = tenantId,
            userId = userId,
            from = from,
            to = to,
            lat = 6.5244,
            lng = 3.3792,
        )

        assertThat(distance).isNotNull()
        assertThat(distance!!).isBetween(1_000.0, 1_250.0)
    }

    @Test
    fun `fixes outside the time window are ignored`(): Unit = runBlocking {
        val userOutsideWindow = UUID.randomUUID()
        MigrationTestSupport.withMigratedDatabase { connection ->
            connection.createStatement().execute(
                """
                INSERT INTO worker_locations
                    (tenant_id, user_id, shift_id, latitude, longitude, recorded_at)
                VALUES ('$tenantId', '$userOutsideWindow', '${UUID.randomUUID()}',
                        6.5244, 3.3792, '${recordedAt.plusDays(3)}')
                ON CONFLICT (user_id, recorded_at) DO NOTHING
                """
            )
        }

        val distance = repository.nearestFixDistanceMeters(
            tenantId = tenantId,
            userId = userOutsideWindow,
            from = from,
            to = to,
            lat = 6.5244,
            lng = 3.3792,
        )

        assertThat(distance).isNull()
    }
}
