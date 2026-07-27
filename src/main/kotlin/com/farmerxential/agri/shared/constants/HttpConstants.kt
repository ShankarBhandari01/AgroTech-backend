package com.farmerxential.agri.shared.constants

/**
 * Header and cookie names shared across the security/request-context files (JwtRequestExtractor,
 * CurrentTenantArgumentResolver, JwtServerAuthenticationConverter, AuditLogWebFilter,
 * CorrelationIdWebFilter) and AuthController. These were previously each hardcoded as separate
 * string literals in every file that needed them.
 */
object HttpConstants {
    const val TENANT_HEADER = "X-Tenant"
    const val TENANT_HEADER_LOWERCASE = "x-tenant"
    const val AUTHORIZATION_HEADER = "Authorization"
    const val BEARER_PREFIX = "Bearer "
    const val ACCESS_COOKIE_NAME = "accessToken"
    const val REFRESH_COOKIE_NAME = "refreshToken"
    const val CORRELATION_ID_HEADER = "X-Correlation-ID"
    const val RETRY_AFTER_HEADER = "Retry-After"
}
