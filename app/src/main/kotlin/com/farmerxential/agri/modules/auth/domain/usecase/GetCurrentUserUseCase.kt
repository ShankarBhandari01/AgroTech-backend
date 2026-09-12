package com.farmerxential.agri.modules.auth.domain.usecase

import com.farmerxential.agri.core.cache.TenantScopedCache
import com.farmerxential.agri.core.cache.getOrLoad
import com.farmerxential.agri.core.config.CacheProperties
import com.farmerxential.agri.contracts.identity.AccountKind
import com.farmerxential.agri.contracts.tenant.TenantType
import com.farmerxential.agri.modules.auth.dto.response.CurrentUserResponse
import com.farmerxential.agri.modules.auth.dto.response.ExtensionWorkerProfileSummary
import com.farmerxential.agri.modules.auth.dto.response.FarmerProfileSummary
import com.farmerxential.agri.modules.auth.dto.response.OfficeProfileSummary
import com.farmerxential.agri.modules.auth.dto.response.RoleWithPermissions
import com.farmerxential.agri.modules.auth.dto.response.TenantSummary
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonTypeRef
import io.r2dbc.postgresql.codec.Json
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * Backs GET /auth/me. Mirrors the Drizzle `with: { tenant, roles: { role: { rolePermissions:
 * { permission } } }, extensionWorker: { region, specialties: { specialty } }, farmer: { region },
 * officeProfile }` join Nest uses — but assembled in a single Postgres function
 * (get_current_user_profile) rather than N sequential repository calls, matching the same
 * one-round-trip pattern already used for login (authenticate_user). The function returns the
 * nested pieces as jsonb; this use case just deserializes each column into its response type.
 */
@Component
class GetCurrentUserUseCase(
    private val userRepository: UserRepositoryPort,
    private val objectMapper: ObjectMapper,
    private val cache: TenantScopedCache,
    private val cacheProperties: CacheProperties
) {
    /**
     * Keyed by user id beneath the tenant namespace, because this response is one person's profile,
     * roles and permissions — the one place in this application where a cache key that is merely
     * tenant-wide would be a leak between colleagues rather than between organisations.
     *
     * There is deliberately NO eviction. More than a dozen paths change what this returns — role
     * assignment, permission grant and revoke, user and profile edits, status changes, registration
     * — and an invalidation net that misses one leaves somebody holding permissions they no longer
     * have, with nothing anywhere to say so. A short window that always ends is the more honest
     * guarantee. Nothing is enforced from this payload: authorisation is checked server-side on
     * every request, so a stale copy changes what the UI offers, never what the API allows.
     *
     * The TTL also has to stay well under the session inactivity window, which slides on refresh
     * rather than on this call (see DeviceSessionServiceImpl).
     */
    suspend fun execute(userId: String): CurrentUserResponse {
        val userUuid = try {
            UUID.fromString(userId)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("Not authenticated")
        }

        return cache.getOrLoad(CACHE_NAME, userUuid.toString(), cacheProperties.currentUser) {
            load(userUuid)
        }
    }

    private suspend fun load(userUuid: UUID): CurrentUserResponse {
        val row = userRepository.getCurrentUserProfile(userUuid)
            ?: throw IllegalArgumentException("Not authenticated")

        val tenant = row.tenant?.toObject<TenantSummary>()
        val roles = row.roles.toObject<List<RoleWithPermissions>>()

        return CurrentUserResponse(
            userId = row.userId.toString(),
            email = row.email,
            firstName = row.firstName,
            lastName = row.lastName,
            phone = row.phone,
            status = row.status,
            referenceNo = row.referenceNo,
            tenant = tenant,
            // Computed here rather than stored, so it cannot go stale and cannot be granted. The
            // tenant's type comes from the same profile row the database just returned.
            accountKind = AccountKind.of(
                tenantType = tenant?.type?.let { runCatching { TenantType.valueOf(it) }.getOrNull() },
                roleNames = roles.map { it.name },
            ),
            roles = roles,
            extensionWorkerProfile = row.extensionWorker?.toObject<ExtensionWorkerProfileSummary>(),
            farmerProfile = row.farmer?.toObject<FarmerProfileSummary>(),
            officeProfile = row.officeProfile?.toObject<OfficeProfileSummary>()
        )
    }

    private inline fun <reified T> Json.toObject(): T =
        objectMapper.readValue(asString(), jacksonTypeRef<T>())

    private companion object {
        const val CACHE_NAME = "current_user"
    }
}
