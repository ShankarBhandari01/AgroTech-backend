package com.farmerxential.agri.notifications

import com.farmerxential.agri.contracts.identity.UserDirectory
import com.farmerxential.agri.contracts.notification.InboxEntry
import com.farmerxential.agri.contracts.notification.NotificationInboxWriter
import com.farmerxential.agri.core.notifications.FarmerReviewDecided
import com.farmerxential.agri.infra.notifications.NotificationDispatcherImpl
import com.farmerxential.agri.core.notifications.NotificationPayload
import com.farmerxential.agri.core.notifications.RealtimeNotificationPublisher
import com.fasterxml.jackson.databind.ObjectMapper
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import java.util.UUID

/**
 * The review outcome goes to the one worker who submitted the farmer — on BOTH sinks. A per-user
 * event that quietly fell back to the role fan-out would tell every extension worker in the tenant
 * how somebody else's submission went, which is the failure this targeting exists to prevent.
 */
class FarmerReviewDecidedTest {

    private val tenantId = UUID.randomUUID()
    private val farmerId = UUID.randomUUID()
    private val workerId = UUID.randomUUID()

    private fun decided(status: String, reason: String? = null) = FarmerReviewDecided(
        tenantId = tenantId, farmerId = farmerId, farmerName = "Ada Obi",
        status = status, reason = reason, workerId = workerId
    )

    private fun dispatcher(
        users: UserDirectory,
        inbox: NotificationInboxWriter,
        realtime: RealtimeNotificationPublisher
    ) = NotificationDispatcherImpl(
        users = users,
        tenants = mockk(relaxed = true),
        templates = mockk(relaxed = true),
        repository = mockk(relaxed = true),
        outboxService = mockk(relaxed = true),
        objectMapper = ObjectMapper(),
        inbox = inbox,
        realtime = realtime
    )

    @Test
    fun `one inbox row, addressed to the submitting worker, with no role lookup`() = runTest {
        // NOT relaxed: a call to findByRolesInTenant means the per-user branch was skipped.
        val users: UserDirectory = mockk()
        val inbox: NotificationInboxWriter = mockk()
        val written = slot<List<InboxEntry>>()
        coEvery { inbox.write(capture(written)) } returns 1

        dispatcher(users, inbox, mockk(relaxed = true)).dispatch(decided("APPROVED"))

        assertEquals(1, written.captured.size)
        assertEquals(workerId, written.captured.single().userId)
        assertEquals(tenantId, written.captured.single().tenantId)
        coVerify(exactly = 0) { users.findByRolesInTenant(any(), any()) }
    }

    @Test
    fun `the live push is targeted at that worker and nobody else`() = runTest {
        val realtime: RealtimeNotificationPublisher = mockk()
        val pushed = slot<NotificationPayload>()
        every { realtime.broadcastStatus(capture(pushed)) } returns Unit

        dispatcher(mockk(), mockk(relaxed = true), realtime)
            .dispatch(decided("REJECTED", reason = "NIN does not match"))

        assertEquals(workerId.toString(), pushed.captured.targetUserId)
        assertEquals(tenantId.toString(), pushed.captured.tenantId)
        assertEquals("FARMER_REVIEW_DECIDED", pushed.captured.status)
        // Empty, not a role list: the audience is the id above. A role here would widen delivery.
        assertEquals(emptyList<String>(), pushed.captured.audienceRoles)
    }

    @Test
    fun `a rejection and a later approval are separate notifications`() = runTest {
        // Same farmer, same worker — if the dedupe key ignored the outcome, the worker would be
        // told they were rejected and never hear that the corrected profile was approved.
        assertNotEquals(decided("REJECTED").dedupeKey, decided("APPROVED").dedupeKey)
    }
}
