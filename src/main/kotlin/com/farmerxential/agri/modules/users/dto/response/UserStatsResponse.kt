package com.farmerxential.agri.modules.users.dto.response

/**
 * Tenant-wide directory counts for the admin stat cards. `byRole` is keyed by role name (FARMER,
 * EXTENSION_WORKER, …); `pendingReview` is farmers awaiting verification. All computed from the same
 * countAllByTenantFiltered used by the list, so filters and totals can never drift.
 */
data class UserStatsResponse(
    val total: Long,
    val active: Long,
    val disabled: Long,
    val byRole: Map<String, Long>,
    val pendingReview: Long
)
