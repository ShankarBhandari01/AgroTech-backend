package com.farmerxential.agri.infra.websocket

import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.stereotype.Component
import org.springframework.web.reactive.socket.WebSocketHandler
import org.springframework.web.reactive.socket.WebSocketSession
import reactor.core.publisher.Mono
import reactor.core.publisher.Sinks

data class NotificationPayload(
    val status: String,
    val jobId: String,
    val tenantId: String,
    val taskType: String = "FARMER_RISK",
    val result: Any? = null,
    val error: String? = null
)

/**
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
) : WebSocketHandler {
    private val logger = LoggerFactory.getLogger(AppNotificationWebSocketHandler::class.java)

    private val sink = Sinks.many().multicast().onBackpressureBuffer<NotificationPayload>()

    fun broadcastStatus(payload: NotificationPayload) {
        logger.info("[WS] broadcast tenantId=${payload.tenantId} jobId=${payload.jobId} status=${payload.status}")
        sink.tryEmitNext(payload)
    }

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
            .cast(JwtAuthenticationToken::class.java)
            .map { it.token.getClaimAsString("tenantId") }
            .switchIfEmpty(Mono.defer {
                logger.warn("[WS] session=${session.id} rejected: no authenticated principal")
                session.close().then(Mono.empty())
            })
            .flatMap { tenantId ->
                if (tenantId == null) {
                    logger.warn("[WS] session=${session.id} rejected: token has no tenantId claim")
                    session.close()
                } else {
                    logger.info("[WS] session=${session.id} connected, tenantId=$tenantId")
                    val output = sink.asFlux()
                        .filter { it.tenantId == tenantId }
                        .doOnNext { logger.info("[WS] session=${session.id} -> jobId=${it.jobId} status=${it.status}") }
                        .map { payload -> session.textMessage(objectMapper.writeValueAsString(payload)) }
                    session.send(output)
                        .doFinally { logger.info("[WS] session=${session.id} disconnected (tenantId=$tenantId)") }
                }
            }
            .onErrorResume {
                logger.warn("[WS] session=${session.id} rejected: ${it.message}")
                session.close()
            }
    }
}
