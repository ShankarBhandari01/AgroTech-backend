package com.farmerxential.agri.core.utils

import java.util.UUID

/**
 * Interface contract for resolving X-Tenant header strings (UUID string or slug) to a tenant UUID.
 */
interface TenantResolver {
    suspend fun resolve(tenantIdOrSlug: String): UUID?
}
