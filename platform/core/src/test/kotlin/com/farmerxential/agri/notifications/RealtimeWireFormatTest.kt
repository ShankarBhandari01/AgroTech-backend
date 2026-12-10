package com.farmerxential.agri.notifications

import com.farmerxential.agri.core.notifications.NotificationPayload
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.registerKotlinModule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The browser never subscribes to Redis — it cannot: the topic carries every tenant's traffic, and
 * the per-session filter that narrows it to one tenant and one audience is the security boundary.
 * The WebSocket is the frontend's subscription.
 *
 * But the payload now takes a hop it did not take before. It used to go straight from the producer
 * to `objectMapper.writeValueAsString(payload)`; it now serialises into Redis, comes back, and is
 * serialised again on the way to the socket. `NotificationPayload.result` is `Any?`, so a typed
 * object goes in and a LinkedHashMap comes out.
 *
 * These tests pin that the bytes the browser receives are unchanged by that hop. If they ever
 * differ, the frontend breaks silently — it reads fields off `result` without validation, so a
 * renamed or reordered key surfaces as a blank card rather than an error.
 */
class RealtimeWireFormatTest {

    /** The same mapper shape the app uses for both the codec and the socket. */
    private val mapper: ObjectMapper = ObjectMapper().registerKotlinModule()

    /** Serialise, cross Redis, come back — what the topic codec does to a payload. */
    private fun roundTrip(payload: NotificationPayload): NotificationPayload =
        mapper.readValue(mapper.writeValueAsString(payload), NotificationPayload::class.java)

    @Test
    fun `a map result survives the topic byte for byte`() {
        val payload = NotificationPayload(
            status = "HIGH_RISK_FARMER_DETECTED",
            jobId = "farmer-1",
            tenantId = "tenant-1",
            result = mapOf(
                "riskScore" to 82.5,
                "dominantHazard" to "drought",
                "recommendedAction" to "irrigate"
            ),
            audienceRoles = listOf("ADMIN", "SUPER_ADMIN", "OWNER")
        )

        val direct = mapper.writeValueAsString(payload)
        val viaTopic = mapper.writeValueAsString(roundTrip(payload))

        assertEquals(direct, viaTopic, "the topic hop must not change what the browser receives")
    }

    @Test
    fun `a nested typed result survives, becoming a map with the same JSON`() {
        // Stands in for PythonMlResponse: nested objects, a null, mixed numeric types — the shapes
        // that would expose a difference between a POJO and the map it deserialises into.
        val payload = NotificationPayload(
            status = "COMPLETED",
            jobId = "job-1",
            tenantId = "tenant-1",
            taskType = "FARMER_RISK",
            result = mapOf(
                "risk_score_percent" to 48.9,
                "confidence" to 0.672,
                "model_version" to null,
                "probabilities" to mapOf("low" to 0.672, "medium" to 0.192, "high" to 0.137),
                "top_risk_factors" to listOf("Crop Health Index 36/100", "No irrigation available")
            )
        )

        assertEquals(
            mapper.writeValueAsString(payload),
            mapper.writeValueAsString(roundTrip(payload)),
            "nested objects and lists must survive the map conversion unchanged"
        )
    }

    @Test
    fun `the fields the frontend switches on survive exactly`() {
        val payload = NotificationPayload(
            status = "FARMER_PENDING_REVIEW",
            jobId = "farmer-9",
            tenantId = "tenant-1",
            taskType = "FARMER_REVIEW",
            error = null,
            audienceRoles = listOf("ADMIN")
        )

        val back = roundTrip(payload)

        // socket.service.ts dispatches on `status`; NotificationPopover keys its listeners off it.
        assertEquals("FARMER_PENDING_REVIEW", back.status)
        assertEquals("farmer-9", back.jobId)
        assertEquals("tenant-1", back.tenantId)
        assertEquals("FARMER_REVIEW", back.taskType)
        // The audience travels with the message so each instance filters its own sessions.
        assertEquals(listOf("ADMIN"), back.audienceRoles)
    }
}
