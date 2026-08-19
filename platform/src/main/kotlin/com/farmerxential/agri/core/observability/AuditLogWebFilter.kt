package com.farmerxential.agri.core.observability

import com.farmerxential.agri.core.http.ClientIpResolver
import com.farmerxential.agri.core.security.JwtRequestExtractor
import com.farmerxential.agri.core.security.JwtTokenProvider
import com.farmerxential.agri.contracts.observability.ActivityRecorder
import com.farmerxential.agri.contracts.observability.GeoLocator
import com.farmerxential.agri.contracts.observability.ObservationPolicy
import com.farmerxential.agri.core.observability.ViewLogDeduper
import kotlinx.coroutines.reactor.mono
import org.slf4j.LoggerFactory
import org.springframework.http.HttpHeaders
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
    private val activityRecorder: ActivityRecorder,
    private val jwtTokenProvider: JwtTokenProvider,
    private val viewLogDeduper: ViewLogDeduper,
    // Injected rather than owned: what a route means, and which reads are worth recording, are
    // judgements that differ between deployments. This filter asks; it does not decide.
    private val observationPolicy: ObservationPolicy,
    private val geoLocator: GeoLocator
) : WebFilter {

    private val logger = LoggerFactory.getLogger(AuditLogWebFilter::class.java)
    private val auditedMethods = setOf(HttpMethod.POST, HttpMethod.PUT, HttpMethod.PATCH, HttpMethod.DELETE)

    override fun filter(exchange: ServerWebExchange, chain: WebFilterChain): Mono<Void> {
        val resource = resourcePath(exchange)
        // The auth/* paths below are recorded by the code that handles them, which is the only
        // place the user id is known: these requests carry no usable JWT (login has not issued one
        // yet, refresh runs once the access token has expired, activation is a link in an email).
        // Leaving them here as well would just add a second, unattributed row per event.
        val isMutation = exchange.request.method in auditedMethods
        // A read is audited too, but only when it reads one identified record — see ViewLogPolicy.
        // GET is deliberately NOT added to auditedMethods: that would have the classifier read a
        // view as a mutation and stamp it CREATE or UPDATE.
        val isRecordableView = exchange.request.method == HttpMethod.GET &&
            resource != null &&
            observationPolicy.shouldRecordView(resource)

        if ((!isMutation && !isRecordableView) ||
            resource == null ||
            resource.startsWith("audit-logs") ||
            resource == "auth/login" ||
            resource == "auth/logout" ||
            resource == "auth/refresh" ||
            resource == "auth/activate"
        ) {
            return chain.filter(exchange)
        }

        // The exchange is published into the Reactor context so AuditRecorder can reach it from a
        // service, deep inside the handler, without every service signature growing an exchange
        // parameter. contextWrite applies upstream, which is the handler — so it is visible to the
        // code that runs before doOnTerminate fires.
        return chain.filter(exchange)
            .contextWrite { context -> context.put(ActivityRecorder.EXCHANGE_CONTEXT_KEY, exchange) }
            .doOnTerminate { recordAsync(exchange, resource) }
    }

    private fun recordAsync(exchange: ServerWebExchange, resource: String) {
        // A service that recorded this action already knows things this filter cannot — which
        // record was touched, what it is called, and what actually changed. Writing a second,
        // poorer row for the same request would leave every reviewed farmer appearing twice.
        if (exchange.attributes[ActivityRecorder.HANDLED_ATTRIBUTE] == true) return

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

        // A read collapses to one row per person per record per minute. Checked here rather than in
        // filter() because it needs the user id, which is only known once the token is decoded — and
        // it runs after the response has completed, so the Redis round trip is off the request path.
        if (request.method == HttpMethod.GET &&
            !viewLogDeduper.shouldRecord(tenantIdStr, userId?.toString() ?: return, resource)
        ) {
            return
        }

        val (actionType, entityType) = observationPolicy.classify(request.method, resource)
        val userAgent = request.headers.getFirst(HttpHeaders.USER_AGENT)
        val uaInfo = observationPolicy.describeClient(userAgent)
        val clientIp = ClientIpResolver.resolve(request)
        // Safe here only because this whole method already runs after the response completed. It is
        // a cached lookup that fails soft, so the row is written either way.
        val geo = geoLocator.locate(clientIp)

        activityRecorder.record(
            tenantId = tenantIdStr,
            userId = userId,
            action = request.method.name(),
            resource = resource,
            resourceId = resourceId,
            status = if (statusCode in 200..399) "SUCCESS" else "FAILED",
            // ClientIpResolver, not remoteAddress: the socket peer is always the local proxy hop,
            // which is why every row in this table used to read 127.0.0.1. Merged in from the
            // client-IP fix, which changed this same line while this branch was moving the file.
            ipAddress = clientIp,
            userAgent = userAgent,
            actionType = actionType,
            entityType = entityType,
            deviceType = uaInfo.deviceType,
            osName = uaInfo.osName,
            browserName = uaInfo.browserName,
            geoCountry = geo.country,
            geoRegion = geo.region,
            geoCity = geo.city,        )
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
