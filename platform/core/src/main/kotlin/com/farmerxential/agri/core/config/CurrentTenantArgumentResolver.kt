package com.farmerxential.agri.core.config

import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.shared.constants.DataConstants
import com.farmerxential.agri.shared.constants.HttpConstants
import org.slf4j.LoggerFactory
import org.springframework.core.MethodParameter
import org.springframework.core.ReactiveAdapterRegistry
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.web.reactive.BindingContext
import org.springframework.web.reactive.result.method.HandlerMethodArgumentResolverSupport
import org.springframework.web.server.ServerWebExchange
import reactor.core.publisher.Mono
import java.security.Principal

/**
 * Resolves a `@CurrentTenant String` parameter to the request's tenant.
 *
 * Trust order: the **authenticated JWT's `tenantId` claim first**, the `X-Tenant` header only as a
 * fallback. This matters because the header is client-controlled: a user with a valid token for
 * tenant A could otherwise send `X-Tenant: B` and have every `@CurrentTenant` endpoint operate on
 * tenant B. Binding authenticated requests to the token's own tenant closes that cross-tenant gap.
 *
 * The header path is retained ONLY for unauthenticated requests that legitimately have no token yet
 * — login and self-registration — where there is no principal to read the claim from. Once a request
 * is authenticated, the header can never override the JWT (a divergence is logged and ignored).
 *
 * Async (not SyncHandlerMethodArgumentResolver): the principal is read from the reactive security
 * context via [ServerWebExchange.getPrincipal], which is a Mono.
 */
class CurrentTenantArgumentResolver(
    reactiveAdapterRegistry: ReactiveAdapterRegistry
) : HandlerMethodArgumentResolverSupport(reactiveAdapterRegistry) {

    private val logger = LoggerFactory.getLogger(CurrentTenantArgumentResolver::class.java)

    override fun supportsParameter(parameter: MethodParameter): Boolean {
        return parameter.hasParameterAnnotation(CurrentTenant::class.java) &&
            parameter.parameterType == String::class.java
    }

    override fun resolveArgument(
        parameter: MethodParameter,
        bindingContext: BindingContext,
        exchange: ServerWebExchange
    ): Mono<Any> {
        val defaultValue = parameter.getParameterAnnotation(CurrentTenant::class.java)?.defaultValue
            ?: DataConstants.DEFAULT_TENANT_ID
        val headerTenant = exchange.request.headers.getFirst(HttpConstants.TENANT_HEADER)
            ?: exchange.request.headers.getFirst(HttpConstants.TENANT_HEADER_LOWERCASE)

        return exchange.getPrincipal<Principal>()
            .map { principal ->
                val claimTenant = (principal as? JwtAuthenticationToken)?.token?.getClaimAsString("tenantId")
                if (claimTenant != null && claimTenant.isNotBlank()) {
                    if (headerTenant != null && !headerTenant.equals(claimTenant, ignoreCase = true)) {
                        logger.warn(
                            "X-Tenant header '{}' differs from the authenticated JWT tenant '{}' — using the JWT, ignoring the header.",
                            headerTenant, claimTenant
                        )
                    }
                    claimTenant as Any
                } else {
                    // Authenticated but tenant-less token (shouldn't happen) — fall back to header/default.
                    (headerTenant ?: defaultValue) as Any
                }
            }
            // No principal: an unauthenticated route (login / self-registration). These have no token
            // yet and legitimately carry the tenant in the header.
            .defaultIfEmpty((headerTenant ?: defaultValue) as Any)
    }
}
