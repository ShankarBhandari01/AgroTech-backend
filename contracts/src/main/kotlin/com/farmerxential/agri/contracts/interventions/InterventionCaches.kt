package com.farmerxential.agri.contracts.interventions

/**
 * The cache entries an intervention write invalidates.
 *
 * Shared rather than duplicated because a cache name that drifts between the reader and the writer
 * does not fail — it silently stops evicting, and the list serves stale rows until the TTL catches
 * it.
 */
object InterventionCaches {
    /** Backs both GET /admin-dashboard/interventions and /interventions-report. */
    const val DASHBOARD_LIST = "dashboard_interventions"

    /** Namespaced per tenant by TenantScopedCache, so a bare key is enough here. */
    const val DASHBOARD_LIST_KEY = "all"
}
