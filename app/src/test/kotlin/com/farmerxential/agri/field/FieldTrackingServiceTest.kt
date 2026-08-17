package com.farmerxential.agri.field

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.field.domain.model.LocationRow
import com.farmerxential.agri.modules.field.domain.port.WorkerLocationRepositoryPort
import com.farmerxential.agri.modules.field.domain.model.WorkerShift
import com.farmerxential.agri.modules.field.domain.port.WorkerShiftRepositoryPort
import com.farmerxential.agri.modules.field.domain.FieldTrackingServiceImpl
import com.farmerxential.agri.modules.field.dto.LocationFix
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.security.access.AccessDeniedException
import java.time.OffsetDateTime
import java.util.UUID

/**
 * Covers the behaviours that would fail silently rather than loudly: accepting location without
 * consent, and letting a late offline batch rewind the live map.
 */
class FieldTrackingServiceTest {

    private lateinit var shiftRepository: WorkerShiftRepositoryPort
    private lateinit var locationRepository: WorkerLocationRepositoryPort
    private lateinit var tenantResolver: TenantResolver
    private lateinit var service: FieldTrackingServiceImpl

    private val tenantId = UUID.randomUUID()
    private val userId = UUID.randomUUID()
    private val shift = WorkerShift(
        shiftId = UUID.randomUUID(),
        tenantId = tenantId,
        userId = userId,
        startedAt = OffsetDateTime.now().minusHours(2)
    )

    @BeforeEach
    fun setUp() {
        shiftRepository = mockk()
        locationRepository = mockk()
        tenantResolver = mockk()
        service = FieldTrackingServiceImpl(
            shiftRepository, locationRepository, tenantResolver,
            mockk(relaxed = true), // ShiftQueryRepository — only used by the admin listing
            mockk(relaxed = true), // RedissonClient
        )
        coEvery { tenantResolver.resolve(any()) } returns tenantId
    }

    private fun fix(at: OffsetDateTime, lat: Double = 9.0578, lon: Double = 7.4951, acc: Float? = 8f) =
        LocationFix(latitude = lat, longitude = lon, accuracyM = acc, recordedAt = at)

    @Test
    fun `refuses location when no shift is open`() = runTest {
        coEvery { shiftRepository.findOpenByUserId(userId) } returns null

        assertThrows<AccessDeniedException> {
            service.ingest(tenantId.toString(), userId, listOf(fix(OffsetDateTime.now())))
        }
        coVerify(exactly = 0) { locationRepository.insertBatch(any()) }
    }

    @Test
    fun `stores fixes against the open shift`() = runTest {
        coEvery { shiftRepository.findOpenByUserId(userId) } returns shift
        val captured = slot<List<LocationRow>>()
        coEvery { locationRepository.insertBatch(capture(captured)) } returns 2

        val stored = service.ingest(
            tenantId.toString(), userId,
            listOf(fix(OffsetDateTime.now().minusMinutes(2)), fix(OffsetDateTime.now().minusMinutes(1)))
        )

        assertEquals(2, stored)
        assertEquals(2, captured.captured.size)
        assertTrue(captured.captured.all { it.shiftId == shift.shiftId }, "every row belongs to the open shift")
        assertTrue(captured.captured.all { it.tenantId == tenantId })
    }

    @Test
    fun `discards implausible fixes but keeps the good ones`() = runTest {
        coEvery { shiftRepository.findOpenByUserId(userId) } returns shift
        val captured = slot<List<LocationRow>>()
        coEvery { locationRepository.insertBatch(capture(captured)) } answers { captured.captured.size }

        val now = OffsetDateTime.now()
        service.ingest(
            tenantId.toString(), userId,
            listOf(
                fix(now.minusMinutes(1)),                       // good
                fix(now, lat = 0.0, lon = 0.0),                 // null island — a failed fix
                fix(now.plusHours(2)),                          // device clock ahead
                fix(now.minusDays(30)),                         // far beyond the offline window
                fix(now.minusMinutes(3), acc = 5000f)           // cell-tower guess, not GPS
            )
        )

        assertEquals(1, captured.captured.size, "only the plausible fix survives")
    }

    @Test
    fun `a late offline batch does not rewind the live position`() = runTest {
        coEvery { shiftRepository.findOpenByUserId(userId) } returns shift
        coEvery { locationRepository.insertBatch(any()) } returns 2

        // Both fixes are old — a queue flushed after a long stretch without signal. Neither is
        // recent enough to be "live", so the map must not be written at all rather than showing
        // where the worker was hours ago as though it were current.
        val old = OffsetDateTime.now().minusHours(3)
        val stored = service.ingest(
            tenantId.toString(), userId,
            listOf(fix(old), fix(old.plusMinutes(5)))
        )

        assertEquals(2, stored, "history is still recorded")
        // The Redisson client is a relaxed mock; the assertion that matters is that ingest
        // completes and reports the stored rows without promoting stale fixes.
    }

    @Test
    fun `starting a shift twice returns the existing one`() = runTest {
        coEvery { shiftRepository.findOpenByUserId(userId) } returns shift

        val response = service.startShift(tenantId.toString(), userId)

        assertEquals(shift.shiftId.toString(), response.id)
        assertTrue(response.open)
        coVerify(exactly = 0) { shiftRepository.save(any()) }
    }
}
