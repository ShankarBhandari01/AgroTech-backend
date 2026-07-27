package com.farmerxential.agri.core.security

import com.farmerxential.agri.modules.auth.dto.response.RoleWithPermissions
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonTypeRef
import io.r2dbc.postgresql.codec.Json
import kotlinx.coroutines.reactor.mono
import org.slf4j.LoggerFactory
import org.springframework.security.core.Authentication
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.stereotype.Component
import reactor.core.publisher.Mono
import java.util.UUID

/**
 * Mirrors Nest's PermissionsGuard (common/guards/permissions.guard.ts): '*:*' on the user's side is
 * a universal bypass; otherwise a REQUIRED permission ending in ':*' matches any of the user's
 * permissions sharing that resource prefix, and any other required permission needs an exact
 * match. Required permissions are ANY-of (at least one must pass), matching Nest's
 * `required.some(...)`.
 *
 * Deliberate design deviation from Nest: Nest resolves the caller's permissions from a Redis
 * session blob populated at login (JwtStrategy), which — per Nest's own code — silently collapses
 * to an empty permission set on a Redis-cold fallback to Postgres (dbSession has no `.roles`
 * field), meaning permission checks fail after any Redis flush until the user logs in again. This
 * port instead resolves permissions fresh from Postgres on every check via the existing
 * get_current_user_profile() function (already used for GET /auth/me) — the same data, no
 * additional Redis cache to invent, and no cold-cache blind spot.
 *
 * Exposed as a named bean for @PreAuthorize SpEL: `@permissionChecker.hasAny(authentication, '...')`.
 * Reactive method security supports SpEL expressions that return Mono<Boolean> directly.
 */
@Component("permissionChecker")
class PermissionChecker(
    private val userRepository: UserRepositoryPort,
    private val objectMapper: ObjectMapper
) {
    private val logger = LoggerFactory.getLogger(PermissionChecker::class.java)

    fun hasAny(authentication: Authentication, vararg required: String): Mono<Boolean> {
        val jwt = (authentication as? JwtAuthenticationToken)?.token
        val userId = jwt?.subject?.let {
            try {
                UUID.fromString(it)
            } catch (e: IllegalArgumentException) {
                null
            }
        } ?: return Mono.just(false)

        return mono { checkPermission(userId, required.toList()) }
    }

    private suspend fun checkPermission(userId: UUID, required: List<String>): Boolean {
        if (required.isEmpty()) return true

        val row = userRepository.getCurrentUserProfile(userId) ?: run {
            logger.warn("Permission check found no profile for user $userId")
            return false
        }

        val roles = row.roles.toObject<List<RoleWithPermissions>>()
        val userPermissions = roles.flatMap { role -> role.permissions.map { it.name } }.toSet()

        if (userPermissions.contains(PERMISSION_ALL_WILDCARD)) return true

        return required.any { requiredPerm ->
            if (requiredPerm.endsWith(":*")) {
                val prefix = requiredPerm.substringBefore(":")
                userPermissions.any { it.startsWith(prefix) }
            } else {
                userPermissions.contains(requiredPerm)
            }
        }
    }

    private inline fun <reified T> Json.toObject(): T =
        objectMapper.readValue(asString(), jacksonTypeRef<T>())

    companion object {
        private const val PERMISSION_ALL_WILDCARD = "*:*"
    }
}
