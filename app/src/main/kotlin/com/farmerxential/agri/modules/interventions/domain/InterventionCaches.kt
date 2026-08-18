package com.farmerxential.agri.modules.interventions.domain

/**
 * The cache entries an intervention write invalidates.
 *
 * These live in the interventions module rather than with the dashboard use case that reads them,
 * and the direction matters: `dashboard -> interventions` is an existing edge in the architecture
 * baseline, so the dashboard may import this. The reverse — interventions importing the dashboard
 * use case for its constants — would close that edge into a cycle, which rule 2 of
 * ArchitectureRulesTest exists to reject.
 *
 * Shared rather than duplicated because a cache name that drifts between the reader and the writer
 * does not fail: it silently stops evicting, and the list quietly serves stale rows until the TTL
 * catches it.
 */
object InterventionCaches {
    /** Backs both GET /admin-dashboard/interventions and /interventions-report. */
    const val DASHBOARD_LIST = "dashboard_interventions"

    /** Namespaced per tenant by TenantScopedCache, so a bare key is enough here. */
    const val DASHBOARD_LIST_KEY = "all"
}
