package com.farmerxential.agri.notifications

import com.farmerxential.agri.core.notifications.NotificationPayload
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.registerKotlinModule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Test
import org.redisson.codec.TypedJsonJacksonCodec

/**
 * `AppNotificationWebSocketHandler` subscribes with `topic.addListener(NotificationPayload::class)`,
 * which Redisson only invokes for messages that decode to that type. If the topic's codec decodes
 * to a LinkedHashMap instead, the listener never fires — and because `broadcastStatus` publishes to
 * Redis and only delivers locally when the *publish* fails, nothing reaches any browser at all.
 *
 * RealtimeWireFormatTest round-trips through a bare ObjectMapper, so it cannot see that: it proves
 * the JSON is stable, not that the codec is typed. This uses the real codec, built exactly as the
 * handler builds it.
 */
class RealtimeTopicCodecTest {

    private val mapper: ObjectMapper = ObjectMapper().registerKotlinModule()

    /** Same construction as AppNotificationWebSocketHandler.topic. */
    private val codec = TypedJsonJacksonCodec(NotificationPayload::class.java, mapper)

    private val payload = NotificationPayload(
        status = "COMPLETED",
        jobId = "0f7f4e2e-6d1b-4c9a-9d1e-2b3c4d5e6f70",
        tenantId = "11111111-1111-1111-1111-111111111111",
        taskType = "FARMER_RISK",
        result = mapOf("risk_score_percent" to 82.5),
        audienceRoles = listOf("ADMIN", "SUPER_ADMIN", "OWNER"),
    )

    @Test
    fun `a payload comes back off the topic as a NotificationPayload, not a map`() {
        val decoded = codec.valueDecoder.decode(codec.valueEncoder.encode(payload), null)

        // The listener's type filter is what this is really asserting.
        assertInstanceOf(NotificationPayload::class.java, decoded)
        assertEquals(payload, decoded)
    }

    @Test
    fun `audienceRoles survives the hop, because the per-session filter is read off it`() {
        val decoded = codec.valueDecoder.decode(codec.valueEncoder.encode(payload), null) as NotificationPayload

        // Conn.accepts() drops any payload whose audienceRoles misses the session's roles. Losing
        // the list to null would not fail loudly — it would silently widen delivery to every
        // connected session in the tenant, farmers included.
        assertEquals(listOf("ADMIN", "SUPER_ADMIN", "OWNER"), decoded.audienceRoles)
    }
}
