package com.farmerxential.agri.modules.auth.domain.usecase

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
    private val objectMapper: ObjectMapper
) {
    suspend fun execute(userId: String): CurrentUserResponse {
        val userUuid = try {
            UUID.fromString(userId)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("Not authenticated")
        }

        val row = userRepository.getCurrentUserProfile(userUuid)
            ?: throw IllegalArgumentException("Not authenticated")

        return CurrentUserResponse(
            userId = row.userId.toString(),
            email = row.email,
            firstName = row.firstName,
            lastName = row.lastName,
            phone = row.phone,
            status = row.status,
            referenceNo = row.referenceNo,
            tenant = row.tenant?.toObject<TenantSummary>(),
            roles = row.roles.toObject<List<RoleWithPermissions>>(),
            extensionWorkerProfile = row.extensionWorker?.toObject<ExtensionWorkerProfileSummary>(),
            farmerProfile = row.farmer?.toObject<FarmerProfileSummary>(),
            officeProfile = row.officeProfile?.toObject<OfficeProfileSummary>()
        )
    }

    private inline fun <reified T> Json.toObject(): T =
        objectMapper.readValue(asString(), jacksonTypeRef<T>())
}
