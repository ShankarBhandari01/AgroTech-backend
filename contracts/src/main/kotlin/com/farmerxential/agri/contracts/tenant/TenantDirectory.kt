package com.farmerxential.agri.contracts.tenant

import java.util.UUID

/** Read-only tenant lookups for features that are not `tenant`. Implemented by the tenant module. */
interface TenantDirectory {
    suspend fun findTenant(tenantId: UUID): TenantBrief?
    suspend fun policyFor(tenantId: UUID): TenantPolicy?
}
