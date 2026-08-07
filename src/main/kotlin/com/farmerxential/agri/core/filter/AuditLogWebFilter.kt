package com.farmerxential.agri.core.filter

import com.farmerxential.agri.core.security.JwtRequestExtractor
import com.farmerxential.agri.core.security.JwtTokenProvider
import com.farmerxential.agri.modules.audit.dto.request.CreateAuditLogRequest
import com.farmerxential.agri.modules.audit.domain.usecase.AuditLogService
import com.farmerxential.agri.shared.constants.HttpConstants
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
        // auth/login is recorded by AuthService instead: it is the only place the user id is known
        // at login time, since the request carries no JWT yet (the token is issued in the response).
        // Leaving it here too would just add a second, unattributed row per sign-in.
        if (exchange.request.method !in auditedMethods ||
            resource == null ||
            resource.startsWith("audit-logs") ||
            resource == "auth/login" ||
            resource == "auth/logout"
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

        val tenantIdStr = (if (validToken) jwtTokenProvider.getTenantIdFromToken(token!!) else null)
            ?.takeIf { it.isNotBlank() }
            ?: request.headers.getFirst(HttpConstants.TENANT_HEADER)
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
                ipAddress = request.remoteAddress?.address?.hostAddress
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
