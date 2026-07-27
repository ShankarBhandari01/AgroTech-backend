package com.farmerxential.agri.core.utils

import com.farmerxential.agri.modules.tenant.domain.port.TenantRepositoryPort
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * The X-Tenant header carries either a real tenant UUID or a tenant slug (e.g.
 * "farmerxential-org"). Falling back to UUID.randomUUID()/nameUUIDFromBytes() on parse failure
 * (as several call sites used to) never matches a real tenant row, so this is the one correct
 * resolution path: parse as UUID, else look up by slug.
 */
@Component
class TenantResolver(
    private val tenantRepository: TenantRepositoryPort
) {
    suspend fun resolve(tenantIdOrSlug: String): UUID? {
        return tenantIdOrSlug.toUuidOrNull() ?: tenantRepository.findBySlug(tenantIdOrSlug)?.id
    }

    private fun String.toUuidOrNull(): UUID? = try {
        UUID.fromString(this)
    } catch (e: IllegalArgumentException) {
        null
    }
}
