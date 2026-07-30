package com.farmerxential.agri.core.security

import com.farmerxential.agri.core.enums.RoleEnum
import io.jsonwebtoken.Claims

/**
 * Interface contract for JWT minting, validation, and claim parsing operations.
 */
interface JwtTokenProvider {
    fun generateToken(userId: String, tenantId: String, email: String, roles: List<RoleEnum>, sessionId: String): String
    fun getClaimsFromToken(token: String): Claims
    fun validateToken(token: String): Boolean
    fun getUserIdFromToken(token: String): String
    fun getTenantIdFromToken(token: String): String
    fun getSessionIdFromToken(token: String): String
    fun getRolesFromToken(token: String): List<String>
}
