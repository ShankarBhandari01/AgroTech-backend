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
    fun `a high risk farmer is critical and goes to tenant admins only`() {
        val event = HighRiskFarmerDetected(
            tenantId = tenantId, farmerId = farmerId, riskScore = 82.5,
            dominantHazard = "drought", recommendedAction = "irrigate"
        )

        assertTrue(event.writesToInbox)
        assertEquals(InboxSeverity.CRITICAL, event.severity)
        // Explicitly NOT empty: an empty audience means every authenticated user in the tenant,
        // and tenants have FARMER logins — that would tell one farmer another's holding is at risk.
        assertEquals(listOf("ADMIN", "SUPER_ADMIN", "OWNER"), event.inboxAudienceRoles)
        assertFalse(event.inboxAudienceRoles.contains("FARMER"), "a farmer must not learn another farmer's risk")
        assertFalse(event.inboxAudienceRoles.contains("EXTENSION_WORKER"), "routing is the admin's call, not a field worker's to read unprompted")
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
