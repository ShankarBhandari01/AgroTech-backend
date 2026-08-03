package com.farmerxential.agri.infra.websocket

import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.stereotype.Component
import org.springframework.web.reactive.socket.WebSocketHandler
import org.springframework.web.reactive.socket.WebSocketSession
import reactor.core.publisher.Mono
import reactor.core.publisher.Sinks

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
    private val objectMapper: ObjectMapper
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
                        tenantId?.let { SessionCtx(it, roles) }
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
                val output = sink.asFlux()
                    // Deliver only within the tenant AND to the payload's audience (empty = everyone).
                    .filter { it.tenantId == ctx.tenantId && (it.audienceRoles.isNullOrEmpty() || it.audienceRoles.any { role -> role in ctx.roles }) }
                    .doOnNext { logger.info("[WS] session=${session.id} -> jobId=${it.jobId} status=${it.status}") }
                    .map { payload -> session.textMessage(objectMapper.writeValueAsString(payload)) }
                val inbound = session.receive().then()
                val outbound = session.send(output)

                outbound.and(inbound)
                    .doFinally { logger.info("[WS] session=${session.id} disconnected (tenantId=${ctx.tenantId})") }
            }
            .onErrorResume {
                logger.warn("[WS] session=${session.id} rejected: ${it.message}")
                session.close()
            }
    }

    companion object {
        private const val WS_TOKEN_SUBPROTOCOL = "access_token"
    }

    /** Per-session delivery context, captured once at connect: tenant + the session's role names. */
    private data class SessionCtx(val tenantId: String, val roles: Set<String>)
}
