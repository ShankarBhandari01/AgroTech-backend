package com.farmerxential.agri.contracts.tenant

/**
 * Read-only platform-wide switches, for features that are not `tenant`. Implemented by the tenant
 * module — the same shape as [TenantDirectory], and for the same reason: media needs to know
 * whether a control is on, not how platform settings are stored.
 *
 * Read-only on purpose. Turning a fraud control off is a platform-owner action that goes through
 * the settings endpoint with an audit row; nothing on the upload path should be able to write here.
 */
interface PlatformPolicy {
    /**
     * Whether uploads are fingerprinted and checked for reuse across farmers.
     *
     * Implementations must fail SAFE — if the setting cannot be read, return true. "The settings
     * lookup errored" must never quietly become "skip the fraud check".
     */
    suspend fun photoAuthenticityEnabled(): Boolean
}
