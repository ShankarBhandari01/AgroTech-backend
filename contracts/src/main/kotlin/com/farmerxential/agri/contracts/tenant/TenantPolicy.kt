package com.farmerxential.agri.contracts.tenant

/**
 * The per-tenant policy values other features act on. Absent (null from [TenantDirectory.policyFor])
 * means the tenant has no settings row, which every caller reads as "use the platform default" —
 * deliberately distinct from a row that happens to hold default values.
 */
data class TenantPolicy(
    val autoApproveFarmers: Boolean,
    val sessionTimeoutMins: Int,
)
