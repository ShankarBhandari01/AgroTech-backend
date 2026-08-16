package com.farmerxential.agri.core.security

import org.springframework.security.core.Authentication
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import java.util.UUID

/**
 * Immutable, request-scoped identity of the caller, derived once from the authenticated JWT. Lets
 * controllers and services read who/what they're acting for without each re-parsing `authentication`
 * (userId from the subject, tenant from the claim, roles from the authorities).
 *
 * Obtain it either as a controller parameter (declare `user: CurrentUser` — resolved by type, see
 * CurrentUserArgumentResolver) or anywhere in a suspend call chain via [CurrentUserContext.get].
 *
 * `tenantId` is the raw claim string (same shape `@CurrentTenant` yields), so it drops into the
 * existing TenantResolver.resolve(...) calls unchanged. `roles` have the ROLE_ prefix stripped.
 */
data class CurrentUser(
    val userId: UUID,
    val tenantId: String,
    val email: String?,
    val roles: Set<String>,
    val sessionId: String?,
) {
    fun hasRole(role: String): Boolean = role.removePrefix("ROLE_").uppercase() in roles

    companion object {
        /** Map an authenticated principal to a [CurrentUser], or null if it isn't a usable JWT auth. */
        fun from(authentication: Authentication?): CurrentUser? {
            val jwt = authentication as? JwtAuthenticationToken ?: return null
            val token = jwt.token
            val userId = token.subject?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: return null
            val tenantId = token.getClaimAsString("tenantId")?.takeIf { it.isNotBlank() } ?: return null
            val roles = jwt.authorities.mapNotNull { it.authority?.removePrefix("ROLE_") }.toSet()
            return CurrentUser(
                userId = userId,
                tenantId = tenantId,
                email = token.getClaimAsString("email"),
                roles = roles,
                sessionId = token.getClaimAsString("sessionId"),
            )
        }
    }
}
