package com.farmerxential.agri.modules.tenant.domain.usecase

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.tenant.domain.port.TenantRepositoryPort
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class TenantResolverImpl(
    private val tenantRepository: TenantRepositoryPort
) : TenantResolver {
    override suspend fun resolve(tenantIdOrSlug: String): UUID? {
        return tenantIdOrSlug.toUuidOrNull() ?: tenantRepository.findBySlug(tenantIdOrSlug)?.id
    }

    private fun String.toUuidOrNull(): UUID? = try {
        UUID.fromString(this)
    } catch (e: IllegalArgumentException) {
        null
    }
}
