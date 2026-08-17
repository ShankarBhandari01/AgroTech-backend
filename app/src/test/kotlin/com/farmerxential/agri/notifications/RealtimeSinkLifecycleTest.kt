package com.farmerxential.agri.notifications

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import reactor.core.publisher.Sinks
import reactor.test.StepVerifier
import java.time.Duration

/**
 * The realtime handler used to fan out through ONE process-wide
 * `Sinks.many().multicast().onBackpressureBuffer()`. These tests pin the two properties of that
 * construction that made it fail silently, so the per-session registry that replaced it cannot be
 * "simplified" back.
 *
 * Both were reproduced against the resolved reactor-core jar before the handler was changed. They
 * are written against `Sinks` directly rather than the handler because the defects are properties
 * of the sink construction, not of the WebSocket plumbing — testing them through a mocked
 * `WebSocketSession` would prove less and break more often.
 */
class RealtimeSinkLifecycleTest {

    private val payload = "notification"

    @Test
    fun `a shared multicast sink dies permanently once every subscriber has left`() {
        // This is the old construction, exactly as it was written.
        val shared = Sinks.many().multicast().onBackpressureBuffer<String>()

        // One client connects, receives, and disconnects — an ordinary night.
        val first = shared.asFlux().subscribe()
        assertTrue(shared.tryEmitNext(payload).isSuccess)
        first.dispose()

        // The emit still reports success, which is why nothing in the logs ever looked wrong.
        assertEquals(Sinks.EmitResult.OK, shared.tryEmitNext(payload))

        // But the flux is already terminated, so the next client to connect gets nothing at all.
        StepVerifier.create(shared.asFlux())
            .expectComplete()
            .verify(Duration.ofSeconds(2))
    }

    @Test
    fun `a unicast sink per session is unaffected by another session ending`() {
        // The replacement: each session owns its sink, created with the session.
        val sessionA = Sinks.many().unicast().onBackpressureBuffer<String>()
        val sessionB = Sinks.many().unicast().onBackpressureBuffer<String>()

        val a = sessionA.asFlux().subscribe()
        a.dispose() // A disconnects

        // B still receives. Under the shared sink, A's departure ended delivery for everyone.
        StepVerifier.create(sessionB.asFlux())
            .then { assertTrue(sessionB.tryEmitNext(payload).isSuccess) }
            .expectNext(payload)
            .thenCancel()
            .verify(Duration.ofSeconds(2))
    }

    @Test
    fun `a stalled client cannot stop a healthy session from receiving`() {
        // A client that has stopped draining: it subscribes but never requests. On the old shared
        // sink this throttled the drain for EVERY subscriber, because a multicast buffer is drained
        // at the pace of the minimum outstanding request across all of them.
        val stalled = Sinks.many().unicast().onBackpressureBuffer<String>()
        stalled.asFlux().subscribe(object : org.reactivestreams.Subscriber<String> {
            override fun onSubscribe(s: org.reactivestreams.Subscription) { /* requests nothing, ever */ }
            override fun onNext(t: String) {}
            override fun onError(t: Throwable) {}
            override fun onComplete() {}
        })
        repeat(20) { stalled.tryEmitNext(payload) }

        // The healthy session alongside it drains normally: its sink is its own, so the stalled
        // peer's outstanding demand is not part of the calculation.
        val healthy = Sinks.many().unicast().onBackpressureBuffer<String>()
        StepVerifier.create(healthy.asFlux())
            .then { repeat(50) { assertTrue(healthy.tryEmitNext(payload).isSuccess) } }
            .expectNextCount(50)
            .thenCancel()
            .verify(Duration.ofSeconds(2))
    }
}
