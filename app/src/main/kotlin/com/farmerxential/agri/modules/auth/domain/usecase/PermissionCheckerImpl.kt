package com.farmerxential.agri.modules.auth.domain.usecase

import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.core.security.PermissionChecker
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.auth.dto.response.RoleWithPermissions
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonTypeRef
import io.r2dbc.postgresql.codec.Json
import kotlinx.coroutines.reactive.awaitFirstOrNull
import kotlinx.coroutines.reactor.mono
import org.slf4j.LoggerFactory
import org.springframework.security.core.Authentication
import org.springframework.security.core.context.ReactiveSecurityContextHolder
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.stereotype.Component
import reactor.core.publisher.Mono
import java.util.UUID

@Component("permissionChecker")
class PermissionCheckerImpl(
    private val userRepository: UserRepositoryPort,
    private val objectMapper: ObjectMapper
) : PermissionChecker {
    private val logger = LoggerFactory.getLogger(PermissionCheckerImpl::class.java)

    override fun check(authentication: Authentication, rolesCsv: String, vararg required: String): Mono<Boolean> {
        val allowedRoles = rolesCsv.split(",")
            .mapNotNull { it.trim().takeIf(String::isNotEmpty)?.let { role -> "ROLE_$role" } }
            .toSet()
        val roleOk = allowedRoles.isEmpty() ||
            authentication.authorities.any { it.authority in allowedRoles }
        if (!roleOk) return Mono.just(false)
        return hasAny(authentication, *required)
    }

    override fun hasAny(authentication: Authentication, vararg required: String): Mono<Boolean> {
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

    override suspend fun hasAny(user: CurrentUser, vararg required: String): Boolean =
        checkPermission(user.userId, required.toList())

    override suspend fun hasAnyCurrent(vararg required: String): Boolean {
        val auth = ReactiveSecurityContextHolder.getContext().awaitFirstOrNull()?.authentication ?: return false
        val userId = CurrentUser.from(auth)?.userId ?: return false
        return checkPermission(userId, required.toList())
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
