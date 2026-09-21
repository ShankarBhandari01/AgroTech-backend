package com.farmerxential.agri.infra.websocket

import com.farmerxential.agri.core.notifications.*

import com.farmerxential.agri.contracts.identity.UserPresence
import com.fasterxml.jackson.databind.ObjectMapper
import jakarta.annotation.PostConstruct
import jakarta.annotation.PreDestroy
import org.redisson.api.RTopic
import org.redisson.api.RedissonClient
import org.redisson.codec.TypedJsonJacksonCodec
import org.slf4j.LoggerFactory
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.stereotype.Component
import org.springframework.web.reactive.socket.WebSocketHandler
import org.springframework.web.reactive.socket.WebSocketSession
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import reactor.core.publisher.Sinks
import reactor.core.scheduler.Schedulers
import java.util.concurrent.ConcurrentHashMap

/**
 * WebSocket transport for realtime notifications, and the concrete [RealtimeNotificationPublisher].
 * It stays a public bean only because Spring WebFlux's WebSocketConfig must wire it as a
 * [WebSocketHandler]; every non-framework caller depends on the [RealtimeNotificationPublisher]
 * interface, not on this class.
 *
 * Every connected client used to receive every tenant's prediction status updates over one
 * shared, unauthenticated sink — any WebSocket client, logged in or not, saw every tenant's job
 * results. The handshake is now rejected before this handler even runs unless it carries a valid
 * JWT (see SecurityConfig's pathMatchers("/ws/notifications").authenticated()), and each session's
 * connecting tenant (read off that same validated Jwt) is derived once and used to filter the
 * shared sink down to that tenant's own events only.
 */
@Component
class AppNotificationWebSocketHandler(
    private val objectMapper: ObjectMapper,
    private val presence: UserPresence,
    private val redisson: RedissonClient
) : RealtimeNotificationPublisher, WebSocketHandler {
    private val logger = LoggerFactory.getLogger(AppNotificationWebSocketHandler::class.java)

    /**
     * One sink per live session, not one shared sink for the process.
     *
     * The shared `multicast().onBackpressureBuffer()` it replaces had two silent failure modes.
     * It is built with `autoCancel = true`, so it TERMINATED PERMANENTLY the first time the last
     * subscriber disconnected — every night, when the last person shut their laptop. After that
     * `tryEmitNext` still returned OK and still logged a broadcast, while every new session
     * subscribed to an already-completed flux and received nothing until the process restarted.
     * And its 256-element buffer was shared, drained at the pace of the slowest subscriber, so one
     * stalled browser tab could throttle and then overflow every other user in the deployment.
     *
     * A `unicast` sink per session has neither property: it is created with the session, dies with
     * it, and its buffer is that session's alone.
     */
    private val sessions = ConcurrentHashMap<String, Conn>()

    /**
     * Jackson rather than Redisson's default Kryo, matching RedissonMlTaskQueue. `result` is
     * `Any?` — a map for some producers, a model response for others — and JSON is already the
     * representation it takes on the way to the browser, so this keeps one wire format instead of
     * introducing a second that only Redis sees.
     */
    private val topic: RTopic by lazy {
        redisson.getTopic(TOPIC, TypedJsonJacksonCodec(NotificationPayload::class.java, objectMapper))
    }

    private var listenerId: Int? = null

    /**
     * Publish to every instance, this one included.
     *
     * The message goes to Redis and comes back through [subscribe]'s listener, so the publishing
     * instance delivers through exactly the same path as its peers. Delivering locally here as well
     * would double-send to everyone connected to this JVM, and a local-vs-remote special case is
     * the kind of asymmetry that only shows up under load.
     *
     * A Redis outage falls back to local delivery rather than dropping the message: single-instance
     * behaviour is what this deployment had until now, and it is much better than silence. The
     * inbox row is written by the dispatcher either way, so nothing is lost even if both fail.
     */
    override fun broadcastStatus(payload: NotificationPayload) {
        logger.info("[WS] broadcast tenantId=${payload.tenantId} jobId=${payload.jobId} status=${payload.status}")
        runCatching { topic.publish(payload) }
            .onFailure {
                logger.error("[WS] topic publish failed, falling back to this instance only: {}", it.message)
                deliverLocally(payload)
            }
    }

    /**
     * Registered after construction rather than in an initialiser: the listener captures `this`, and
     * handing a half-built object to another thread is a race worth not having.
     */
    @PostConstruct
    fun subscribe() {
        listenerId = topic.addListener(NotificationPayload::class.java) { _, payload ->
            deliverLocally(payload)
        }
        logger.info("[WS] subscribed to {} for cross-instance delivery", TOPIC)
    }

    /** Without this a context restart leaves the old listener attached and every message arrives twice. */
    @PreDestroy
    fun unsubscribe() {
        listenerId?.let { runCatching { topic.removeListener(it) } }
    }

    /**
     * Fan out to the sessions held by THIS instance.
     *
     * Deliberately separate from [broadcastStatus] so that cross-instance delivery, when it is
     * added, is a change to the publisher and not to the fan-out: `broadcastStatus` publishes to a
     * Redis topic, and this method becomes the topic's subscriber. Every instance — including the
     * publishing one — then delivers through one path rather than two.
     *
     * The audience is decided HERE, before the payload enters a session's sink, rather than by
     * filtering a shared stream per subscriber. A session that is not in the audience never sees
     * the object at all.
     */
    private fun deliverLocally(payload: NotificationPayload) {
        var delivered = 0
        sessions.forEach { (sessionId, conn) ->
            if (!conn.accepts(payload)) return@forEach
            // FAIL_NON_SERIALIZED / FAIL_OVERFLOW are real outcomes, not noise: a session whose
            // buffer is full is a client that has stopped draining, and silently dropping its
            // messages is how "the socket is connected but nothing arrives" happens.
            val result = conn.sink.tryEmitNext(payload)
            if (result.isSuccess) {
                delivered++
                logger.debug("[WS] session={} -> jobId={} status={}", sessionId, payload.jobId, payload.status)
            } else {
                logger.warn("[WS] session={} dropped jobId={} ({})", sessionId, payload.jobId, result)
            }
        }
        if (delivered == 0 && sessions.isNotEmpty()) {
            logger.debug("[WS] no session matched jobId={} audience={}", payload.jobId, payload.audienceRoles)
        }
    }

    // The browser authenticates by connecting with subprotocols ["access_token", <jwt>] (the token
    // rides the Sec-WebSocket-Protocol header, not the URL). Declaring "access_token" as a supported
    // subprotocol makes the server echo it back in the 101 response, so strict clients see a
    // subprotocol they offered actually negotiated — the JWT value itself is never echoed.
    override fun getSubProtocols(): List<String> = listOf(WS_TOKEN_SUBPROTOCOL)

    override fun handle(session: WebSocketSession): Mono<Void> {
        // switchIfEmpty MUST sit before the flatMap, not after: session.send()/session.close()
        // both return Mono<Void>, and a Mono<Void> never emits a value by definition (only
        // onComplete). switchIfEmpty only cares about "did the upstream ever emit onNext" — so
        // chained after the flatMap, it fired for EVERY session, authenticated or not, the moment
        // send() completed (i.e. the instant the session ended), closing it a second time and
        // logging a bogus "no authenticated principal" for sessions that had authenticated fine.
        // Placed here, on the Mono<String?> the tenantId claim is read into, it correctly fires
        // only when handshakeInfo.principal itself never emitted a principal at all.
        return session.handshakeInfo.principal
            .flatMap { principal ->
                // Capture tenant + roles ONCE at connect, so per-message audience filtering is cheap
                // (no DB lookup per payload). Roles come straight from the JWT's granted authorities.
                val ctx = when (principal) {
                    is JwtAuthenticationToken -> {
                        val tenantId = principal.token.getClaimAsString("tenantId")
                            ?: principal.tokenAttributes["tenantId"]?.toString()
                        val roles = principal.authorities.mapNotNull { it.authority?.removePrefix("ROLE_") }.toSet()
                        // The JWT subject is the user id (see JwtTokenProviderImpl.subject(userId)).
                        val userId = principal.token.subject
                        tenantId?.let { SessionCtx(it, roles, userId) }
                    }
                    else -> null
                }
                if (ctx != null && ctx.tenantId.isNotBlank()) Mono.just(ctx) else Mono.empty()
            }
            .switchIfEmpty(Mono.defer {
                logger.warn("[WS] session=${session.id} rejected: no authenticated principal or tenantId")
                session.close().then(Mono.empty())
            })
            .flatMap { ctx ->
                logger.info("[WS] session=${session.id} connected, tenantId=${ctx.tenantId}")
                // Mark the user online for the life of this connection so the admin directory's presence
                // dot lights up. markOnline/markOffline are BLOCKING Redisson calls, so they run on the
                // boundedElastic scheduler, never the Netty event loop. Cleaned up in doFinally below.
                val markOnline = if (!ctx.userId.isNullOrBlank()) {
                    Mono.fromRunnable<Void> { presence.markOnline(ctx.tenantId, ctx.userId, session.id) }
                        .subscribeOn(Schedulers.boundedElastic())
                } else {
                    Mono.empty()
                }

                // Presence heartbeat. The Redis key carries a short TTL, so it has to be re-applied
                // while the socket is open — that is what makes an abandoned connection (closed lid,
                // dropped wifi) age out in ~90s instead of lingering for a day. Never completes on
                // its own; it is torn down with the connection because it is merged into the
                // session pipeline below.
                val heartbeat: Mono<Void> = if (!ctx.userId.isNullOrBlank()) {
                    Flux.interval(PRESENCE_HEARTBEAT, PRESENCE_HEARTBEAT)
                        .publishOn(Schedulers.boundedElastic())
                        .doOnNext { presence.markOnline(ctx.tenantId, ctx.userId, session.id) }
                        .then()
                } else {
                    Mono.empty()
                }
                // This session's own sink, registered before send() subscribes so a payload emitted
                // during startup is buffered rather than lost. `unicast` because exactly one
                // subscriber — this session's send pipeline — will ever consume it.
                val conn = Conn(ctx, Sinks.many().unicast().onBackpressureBuffer())
                sessions[session.id] = conn

                val output = conn.sink.asFlux()
                    .map { payload -> session.textMessage(objectMapper.writeValueAsString(payload)) }
                val inbound = session.receive().then()
                val outbound = session.send(output)

                // The heartbeat rides alongside send/receive: whichever of them terminates first ends
                // the connection, and `and` cancels the others — so the ticker cannot outlive the socket.
                markOnline.then(outbound.and(inbound).and(heartbeat))
                    .doFinally {
                        // Deregister FIRST: a session still in the map after its pipeline has ended
                        // is one deliverLocally would emit into forever, and its buffer would be
                        // retained for the life of the process.
                        sessions.remove(session.id)?.sink?.tryEmitComplete()
                        // Off the event loop too — doFinally runs on the terminating thread.
                        if (!ctx.userId.isNullOrBlank()) {
                            Schedulers.boundedElastic().schedule { presence.markOffline(ctx.tenantId, ctx.userId, session.id) }
                        }
                        logger.info("[WS] session=${session.id} disconnected (tenantId=${ctx.tenantId})")
                    }
            }
            .onErrorResume {
                logger.warn("[WS] session=${session.id} rejected: ${it.message}")
                session.close()
            }
    }

    companion object {
        /** One channel for every instance. Namespaced so it cannot collide with the ML queue's keys. */
        private const val TOPIC = "agri:notifications:realtime"

        private const val WS_TOKEN_SUBPROTOCOL = "access_token"

        /** Presence key refresh interval. Must stay comfortably under DeviceSessionServiceImpl.PRESENCE_TTL
         *  (90s) so a live connection never lapses; two consecutive misses mark the user offline. */
        private val PRESENCE_HEARTBEAT: java.time.Duration = java.time.Duration.ofSeconds(30)
    }

    /** Per-session delivery context, captured once at connect: tenant, role names, and the user id. */
    private data class SessionCtx(val tenantId: String, val roles: Set<String>, val userId: String?)

    /** One live connection: who it belongs to, and the sink feeding its socket. */
    private data class Conn(val ctx: SessionCtx, val sink: Sinks.Many<NotificationPayload>) {
        /**
         * Same rule as the filter this replaced: the payload's tenant must match, and an empty or
         * absent audience means everyone in that tenant. A targetUserId narrows further — ANDed,
         * so aiming a message at one person can never widen it to everyone holding their role.
         */
        fun accepts(payload: NotificationPayload): Boolean {
            // Bound locally: NotificationPayload lives in :platform:core, and Kotlin will not smart-cast
            // a public property across a module boundary.
            val roles = payload.audienceRoles
            return payload.tenantId == ctx.tenantId &&
                (payload.targetUserId == null || payload.targetUserId == ctx.userId) &&
                (roles.isNullOrEmpty() || roles.any { it in ctx.roles })
        }
    }
}
