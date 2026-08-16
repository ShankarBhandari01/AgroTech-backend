package com.farmerxential.agri.notifications

import com.farmerxential.agri.core.events.FarmerPendingReviewEvent
import com.farmerxential.agri.core.events.HighRiskFarmerDetectedEvent
import com.farmerxential.agri.core.notifications.FarmerPendingReview
import com.farmerxential.agri.core.notifications.HighRiskFarmerDetected
import com.farmerxential.agri.core.notifications.NotificationDispatcher
import com.farmerxential.agri.core.notifications.NotificationEvent
import com.farmerxential.agri.modules.machinelearning.domain.usecase.PredictionEventListener
import com.fasterxml.jackson.databind.ObjectMapper
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test
import java.util.UUID

/**
 * The listener now states an event and nothing else. It used to construct a `NotificationPayload`
 * for the socket AND a `NotificationEvent` for the inbox at every site, each with its own audience
 * — and three of the five payloads had no audience at all while their inbox counterparts were
 * restricted. These tests pin the property that replaced that: one dispatch per event, carrying one
 * audience, with the realtime shape hanging off the event rather than off the call site.
 */
class PredictionEventListenerInboxTest {

    private val dispatcher: NotificationDispatcher = mockk(relaxed = true)
    private val tenantId = UUID.randomUUID()
    private val farmerId = UUID.randomUUID()

    private val listener = PredictionEventListener(
        predictionRepository = mockk(relaxed = true),
        farmerRepository = mockk(relaxed = true),
        objectMapper = ObjectMapper(),
        notificationDispatcher = dispatcher
    )

    private fun dispatched(): NotificationEvent {
        val captured = slot<NotificationEvent>()
        coVerify { dispatcher.dispatch(capture(captured)) }
        return captured.captured
    }

    @Test
    fun `a pending review dispatches one event carrying both sinks`() {
        runBlocking {
            listener.handleFarmerPendingReview(
                FarmerPendingReviewEvent(
                    farmerId = farmerId.toString(),
                    tenantId = tenantId.toString(),
                    farmerName = "Ada Obi"
                )
            )
        }

        val event = dispatched() as FarmerPendingReview
        assertEquals(farmerId, event.farmerId)
        assertEquals(tenantId, event.tenantId)

        // The one event feeds both sinks: an inbox row and a live push.
        assertEquals(true, event.writesToInbox)
        assertNotNull(event.realtimePayload(), "a pending review is pushed live as well as stored")

        // The status string is what the browser switches on; renaming it is a silent frontend break.
        assertEquals("FARMER_PENDING_REVIEW", event.realtimePayload()!!.status)
    }

    @Test
    fun `a high risk alert dispatches with the admin audience and no invented farmer name`() {
        runBlocking {
            listener.handleHighRiskFarmerDetected(
                HighRiskFarmerDetectedEvent(
                    farmerId = farmerId.toString(),
                    tenantId = tenantId.toString(),
                    riskScore = 82.5,
                    dominantHazard = "drought",
                    recommendedAction = "irrigate"
                )
            )
        }

        val event = dispatched() as HighRiskFarmerDetected
        assertEquals(82.5, event.riskScore)
        // The producing event carries no name; the notification must not invent one.
        assertEquals(null, event.farmerName)
        assertEquals(listOf("ADMIN", "SUPER_ADMIN", "OWNER"), event.audienceRoles)
        assertFalse(event.audienceRoles.contains("FARMER"))
    }

    @Test
    fun `an unparseable tenant id is skipped rather than thrown`() {
        runBlocking {
            listener.handleFarmerPendingReview(
                FarmerPendingReviewEvent(farmerId = farmerId.toString(), tenantId = "not-a-uuid", farmerName = "Ada")
            )
        }
        // Nothing dispatched, and no exception escaped into the caller's prediction bookkeeping.
        coVerify(exactly = 0) { dispatcher.dispatch(any()) }
    }
}
