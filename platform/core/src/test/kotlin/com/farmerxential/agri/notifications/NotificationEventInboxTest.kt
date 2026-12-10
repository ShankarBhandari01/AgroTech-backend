package com.farmerxential.agri.notifications

import com.farmerxential.agri.contracts.notification.InboxSeverity
import com.farmerxential.agri.core.notifications.FarmerPendingReview
import com.farmerxential.agri.core.notifications.HighRiskFarmerDetected
import com.farmerxential.agri.core.notifications.PasswordResetRequested
import com.farmerxential.agri.core.notifications.PredictionCompleted
import com.farmerxential.agri.core.notifications.PredictionFailed
import com.farmerxential.agri.core.notifications.PredictionRunning
import com.farmerxential.agri.core.notifications.UserInvited
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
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
        assertEquals(listOf("ADMIN", "SUPER_ADMIN", "OWNER"), event.audienceRoles)
        assertTrue(event.inboxBody.contains("Ada Obi"))
        assertEquals("/dashboard/admin/reviews?farmerId=$farmerId", event.inboxLink)
    }

    @Test
    fun `a high risk farmer is critical and goes to tenant admins only`() {
        val event = HighRiskFarmerDetected(
            tenantId = tenantId, farmerId = farmerId, riskScore = 82.5,
            dominantHazard = "drought", recommendedAction = "irrigate"
        )

        assertTrue(event.writesToInbox)
        assertEquals(InboxSeverity.CRITICAL, event.severity)
        // Explicitly NOT empty: an empty audience means every authenticated user in the tenant,
        // and tenants have FARMER logins — that would tell one farmer another's holding is at risk.
        assertEquals(listOf("ADMIN", "SUPER_ADMIN", "OWNER"), event.audienceRoles)
        assertFalse(event.audienceRoles.contains("FARMER"), "a farmer must not learn another farmer's risk")
        assertFalse(event.audienceRoles.contains("EXTENSION_WORKER"), "routing is the admin's call, not a field worker's to read unprompted")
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

    @Test
    fun `the prediction lifecycle is realtime only and admin-scoped`() {
        val running = PredictionRunning(tenantId = tenantId, jobId = "job-1", taskType = "FARMER_RISK")
        val completed = PredictionCompleted(tenantId = tenantId, jobId = "job-1", taskType = "FARMER_RISK", result = null)
        val failed = PredictionFailed(tenantId = tenantId, jobId = "job-1", taskType = "FARMER_RISK", error = "boom")

        listOf(running, completed, failed).forEach { event ->
            // Realtime yes, history no. A finished or failed job is not something anyone opens a
            // bell menu to read, and one row per started job would bury what matters. Flipping this
            // is a one-line change on the event — which is the point of consolidating delivery.
            assertFalse(event.writesToInbox, "${event::class.simpleName} must not write an inbox row")
            assertNotNull(event.realtimePayload(), "${event::class.simpleName} must be pushed live")

            // Never empty: empty means every authenticated socket in the tenant, farmer logins
            // included, and these carry a named job for one tenant's farm.
            assertEquals(listOf("ADMIN", "SUPER_ADMIN", "OWNER"), event.audienceRoles)
        }

        // The status strings the browser switches on. Renaming one is a silent frontend break
        // rather than a compile error, so they are pinned here.
        assertEquals("RUNNING", running.realtimePayload()!!.status)
        assertEquals("COMPLETED", completed.realtimePayload()!!.status)
        assertEquals("FAILED", failed.realtimePayload()!!.status)
        assertEquals("boom", failed.realtimePayload()!!.error)
    }
}
