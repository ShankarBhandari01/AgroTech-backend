package com.farmerxential.agri.modules.audit.controller

import com.farmerxential.agri.core.http.ClientIpResolver
import com.farmerxential.agri.core.security.JwtRequestExtractor
import com.farmerxential.agri.core.security.JwtTokenProvider
import com.farmerxential.agri.modules.audit.dto.request.CreateAuditLogRequest
import com.farmerxential.agri.modules.audit.domain.usecase.AuditLogService
import kotlinx.coroutines.reactor.mono
import org.slf4j.LoggerFactory
import org.springframework.http.HttpMethod
import org.springframework.stereotype.Component
import org.springframework.web.server.ServerWebExchange
import org.springframework.web.server.WebFilter
import org.springframework.web.server.WebFilterChain
import reactor.core.publisher.Mono
import java.util.UUID

/**
 * Automatically records an audit-log entry for every mutating request (POST/PUT/PATCH/DELETE) —
 * use cases no longer need to remember to call AuditLogService.recordLog themselves. Runs after
 * the response completes and is fire-and-forget from the request's point of view (subscribed
 * independently), so a slow or failing audit write never adds latency to, or breaks, the actual
 * response.
 */
@Component
class AuditLogWebFilter(
    private val auditLogService: AuditLogService,
    private val jwtTokenProvider: JwtTokenProvider
) : WebFilter {

    private val logger = LoggerFactory.getLogger(AuditLogWebFilter::class.java)
    private val auditedMethods = setOf(HttpMethod.POST, HttpMethod.PUT, HttpMethod.PATCH, HttpMethod.DELETE)

    override fun filter(exchange: ServerWebExchange, chain: WebFilterChain): Mono<Void> {
        val resource = resourcePath(exchange)
        // The auth/* paths below are recorded by the code that handles them, which is the only
        // place the user id is known: these requests carry no usable JWT (login has not issued one
        // yet, refresh runs once the access token has expired, activation is a link in an email).
        // Leaving them here as well would just add a second, unattributed row per event.
        if (exchange.request.method !in auditedMethods ||
            resource == null ||
            resource.startsWith("audit-logs") ||
            resource == "auth/login" ||
            resource == "auth/logout" ||
            resource == "auth/refresh" ||
            resource == "auth/activate"
        ) {
            return chain.filter(exchange)
        }

        return chain.filter(exchange)
            .doOnTerminate { recordAsync(exchange, resource) }
    }

    private fun recordAsync(exchange: ServerWebExchange, resource: String) {
        mono { record(exchange, resource) }
            .subscribe(
                {},
                { e ->
                    logger.warn(
                        "Failed to record audit log for ${exchange.request.method} ${exchange.request.path}: ${e.message}"
                    )
                }
            )
    }

    private suspend fun record(exchange: ServerWebExchange, resource: String) {
        val request = exchange.request
        val token = JwtRequestExtractor.extractToken(exchange)
        val validToken = token != null && jwtTokenProvider.validateToken(token)

        // The tenant comes from the signed token and nowhere else. It used to fall back to the
        // X-Tenant header, which is caller-supplied and unverified on a request with no valid token
        // — so anyone could POST an unauthenticated endpoint with someone else's tenant slug and
        // write rows into that organisation's audit trail. Not a data leak, but an audit trail an
        // outsider can write to is not evidence of anything.
        //
        // Requests that legitimately have no token are audited by the code that handles them, which
        // knows the tenant AND the user: login and refresh in AuthService, activation in
        // InviteTokenService, logout in AuthController. That is strictly better than what this
        // fallback produced — every row it wrote had user_id NULL.
        val tenantIdStr = (if (validToken) jwtTokenProvider.getTenantIdFromToken(token!!) else null)
            ?.takeIf { it.isNotBlank() }
            ?: return

        val userId = if (validToken) jwtTokenProvider.getUserIdFromToken(token!!).toUuidOrNull() else null
        val resourceId = resource.substringAfterLast('/').toUuidOrNull()?.toString()
        val statusCode = exchange.response.statusCode?.value() ?: 0

        auditLogService.recordLog(
            tenantIdStr,
            CreateAuditLogRequest(
                userId = userId,
                action = request.method.name(),
                resource = resource,
                resourceId = resourceId,
                status = if (statusCode in 200..399) "SUCCESS" else "FAILED",
                // The socket peer is always the local proxy hop, which is why every row in the
                // activity log read 127.0.0.1. See ClientIpResolver.
                //
                // The user_agent column exists on the table and nothing populates it — that, and
                // the action being an HTTP verb rather than what happened, are the other two
                // defects behind rows reading "POST / 127.0.0.1". Both are enrichment work rather
                // than this fix: see docs/superpowers/specs/2026-08-18-activity-audit-enrichment-design.md
                ipAddress = ClientIpResolver.resolve(request)
            )
        )
    }

    /** e.g. /api/v1/farmers/{id} -> "farmers/{id}" — strips the configured webflux base-path. */
    private fun resourcePath(exchange: ServerWebExchange): String? {
        val segments = exchange.request.path.value().trim('/').split('/').filter { it.isNotBlank() }
        val withoutPrefix = segments.dropWhile { it == "api" || it.matches(Regex("v\\d+")) }
        return withoutPrefix.joinToString("/").ifBlank { null }
    }

    private fun String.toUuidOrNull(): UUID? = try {
        UUID.fromString(this)
    } catch (e: IllegalArgumentException) {
        null
    }
}
