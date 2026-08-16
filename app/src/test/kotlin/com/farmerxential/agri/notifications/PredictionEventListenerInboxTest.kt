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
