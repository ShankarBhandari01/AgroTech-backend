package com.farmerxential.agri.infra.websocket

import com.farmerxential.agri.modules.auth.domain.usecase.DeviceSessionService
import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.stereotype.Component
import org.springframework.web.reactive.socket.WebSocketHandler
import org.springframework.web.reactive.socket.WebSocketSession
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import reactor.core.publisher.Sinks
import reactor.core.scheduler.Schedulers

/**
 * WebSocket transport for realtime notifications, and the concrete [RealtimeNotificationPublisher].
 * It stays a public bean only because Spring WebFlux's WebSocketConfig must wire it as a
 * [WebSocketHandler]; every non-framework caller depends on the [RealtimeNotificationPublisher]
 * interface, not on this class.
 *
 * Every connected client used to receive every tenant's prediction status updates over one
 * shared, unauthenticated sink — any WebSocket client, logged in or not, saw every tenant's job
 * results. The handshake is now rejected before this handler even runs unless it carries a valid
 * JWT (see SecurityConfig's pathMatchers("/notifications").authenticated()), and each session's
 * connecting tenant (read off that same validated Jwt) is derived once and used to filter the
 * shared sink down to that tenant's own events only.
 */
@Component
class AppNotificationWebSocketHandler(
    private val objectMapper: ObjectMapper,
    private val deviceSessionService: DeviceSessionService
) : RealtimeNotificationPublisher, WebSocketHandler {
    private val logger = LoggerFactory.getLogger(AppNotificationWebSocketHandler::class.java)

    private val sink = Sinks.many().multicast().onBackpressureBuffer<NotificationPayload>()

    override fun broadcastStatus(payload: NotificationPayload) {
        logger.info("[WS] broadcast tenantId=${payload.tenantId} jobId=${payload.jobId} status=${payload.status}")
        sink.tryEmitNext(payload)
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
                    Mono.fromRunnable<Void> { deviceSessionService.markOnline(ctx.tenantId, ctx.userId, session.id) }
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
                        .doOnNext { deviceSessionService.markOnline(ctx.tenantId, ctx.userId, session.id) }
                        .then()
                } else {
                    Mono.empty()
                }
                val output = sink.asFlux()
                    // Deliver only within the tenant AND to the payload's audience (empty = everyone).
                    .filter { it.tenantId == ctx.tenantId && (it.audienceRoles.isNullOrEmpty() || it.audienceRoles.any { role -> role in ctx.roles }) }
                    .doOnNext { logger.info("[WS] session=${session.id} -> jobId=${it.jobId} status=${it.status}") }
                    .map { payload -> session.textMessage(objectMapper.writeValueAsString(payload)) }
                val inbound = session.receive().then()
                val outbound = session.send(output)

                // The heartbeat rides alongside send/receive: whichever of them terminates first ends
                // the connection, and `and` cancels the others — so the ticker cannot outlive the socket.
                markOnline.then(outbound.and(inbound).and(heartbeat))
                    .doFinally {
                        // Off the event loop too — doFinally runs on the terminating thread.
                        if (!ctx.userId.isNullOrBlank()) {
                            Schedulers.boundedElastic().schedule { deviceSessionService.markOffline(ctx.tenantId, ctx.userId, session.id) }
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
        private const val WS_TOKEN_SUBPROTOCOL = "access_token"

        /** Presence key refresh interval. Must stay comfortably under DeviceSessionServiceImpl.PRESENCE_TTL
         *  (90s) so a live connection never lapses; two consecutive misses mark the user offline. */
        private val PRESENCE_HEARTBEAT: java.time.Duration = java.time.Duration.ofSeconds(30)
    }

    /** Per-session delivery context, captured once at connect: tenant, role names, and the user id. */
    private data class SessionCtx(val tenantId: String, val roles: Set<String>, val userId: String?)
}
