package com.farmerxential.agri.core.security

import com.farmerxential.agri.core.enums.RoleEnum
import io.jsonwebtoken.Claims

/**
 * Interface contract for JWT minting, validation, and claim parsing operations.
 */
interface JwtTokenProvider {
    /**
     * [ttlMillis] overrides the configured lifetime, so a tenant's session-timeout setting can bound
     * the ACCESS token as well as the session record. Without that bound the setting cannot log
     * anybody out: the token is stateless and stays valid on its own until it expires, so an idle
     * user keeps working long after their session key has gone.
     */
    fun generateToken(
        userId: String,
        tenantId: String,
        email: String,
        roles: List<RoleEnum>,
        sessionId: String,
        ttlMillis: Long? = null
    ): String
    fun getClaimsFromToken(token: String): Claims
    fun validateToken(token: String): Boolean
    fun getUserIdFromToken(token: String): String
    fun getTenantIdFromToken(token: String): String
    fun getSessionIdFromToken(token: String): String
    fun getRolesFromToken(token: String): List<String>
}
