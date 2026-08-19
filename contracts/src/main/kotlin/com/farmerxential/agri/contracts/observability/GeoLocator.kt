package com.farmerxential.agri.contracts.observability

/**
 * Turns a client address into an approximate location for the audit trail.
 *
 * An interface because the provider is explicitly a swappable detail. The one in use was chosen for
 * being free and keyless; its licence covers non-commercial use only, so it is a stopgap rather than
 * the answer, and replacing it should cost one class and no data migration.
 *
 * Implementations must **never throw and never block a caller meaningfully**. This runs while an
 * audit row is being written, and an audit row must not be lost because a third party was slow or
 * down — an implementation that cannot answer returns [GeoLocation.UNKNOWN].
 */
interface GeoLocator {
    suspend fun locate(ipAddress: String?): GeoLocation
}
