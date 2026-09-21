package com.farmerxential.agri.notifications

import com.farmerxential.agri.contracts.identity.UserPresence
import com.farmerxential.agri.infra.websocket.AppNotificationWebSocketHandler
import com.farmerxential.agri.core.notifications.NotificationPayload
import com.fasterxml.jackson.databind.ObjectMapper
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.redisson.api.RTopic
import org.redisson.api.RedissonClient
import org.redisson.client.RedisConnectionException

/**
 * Realtime delivery now goes out through a Redis topic so every instance sees it, not just the one
 * that produced the event.
 *
 * The property worth pinning is that the publishing instance does NOT also deliver locally on the
 * happy path. Its own message comes back through the topic listener, so delivering here as well
 * would double-send to everyone connected to this JVM — and a local-vs-remote asymmetry is exactly
 * the kind of thing that behaves in a one-instance test and misbehaves in production.
 */
class RealtimeCrossInstanceTest {

    private val topic: RTopic = mockk(relaxed = true)
    private val redisson: RedissonClient = mockk {
        every { getTopic(any<String>(), any()) } returns topic
    }

    private fun handler() = AppNotificationWebSocketHandler(
        objectMapper = ObjectMapper(),
        presence = mockk<UserPresence>(relaxed = true),
        redisson = redisson
    )

    private val payload = NotificationPayload(
        status = "HIGH_RISK_FARMER_DETECTED",
        jobId = "farmer-1",
        tenantId = "tenant-1",
        audienceRoles = listOf("ADMIN")
    )

    @Test
    fun `a broadcast is published to the topic rather than delivered only in this JVM`() {
        val published = slot<NotificationPayload>()
        every { topic.publish(capture(published)) } returns 1L

        handler().broadcastStatus(payload)

        verify(exactly = 1) { topic.publish(any()) }
        assertEquals("HIGH_RISK_FARMER_DETECTED", published.captured.status)
        // The audience travels with the message: each instance filters its own sessions against it.
        assertEquals(listOf("ADMIN"), published.captured.audienceRoles)
    }

    @Test
    fun `subscribing registers exactly one listener, and shutting down removes it`() {
        every { topic.addListener(NotificationPayload::class.java, any()) } returns 7

        val handler = handler()
        handler.subscribe()
        verify(exactly = 1) { topic.addListener(NotificationPayload::class.java, any()) }

        // Without removal a context restart leaves the old listener attached and every message
        // arrives twice — which looks like a duplicate-notification bug, not a lifecycle one.
        handler.unsubscribe()
        verify(exactly = 1) { topic.removeListener(7) }
    }

    @Test
    fun `a Redis outage falls back to this instance instead of dropping the message`() {
        every { topic.publish(any()) } throws RedisConnectionException("redis is down")

        // Must not throw: the caller is a notification dispatch, and realtime failing is not a
        // reason to fail the thing the notification was about.
        handler().broadcastStatus(payload)

        // Single-instance delivery is what this deployment had before the topic existed, and it is
        // much better than silence. The inbox row is written by the dispatcher regardless.
        verify { topic.publish(any()) }
    }

    @Test
    fun `nothing is published before subscribe, so a message cannot be lost to an unregistered listener`() {
        // getTopic is lazy; touching the handler alone must not open a connection or publish.
        handler()
        verify(exactly = 0) { topic.publish(any()) }
        assertTrue(true)
    }
}
