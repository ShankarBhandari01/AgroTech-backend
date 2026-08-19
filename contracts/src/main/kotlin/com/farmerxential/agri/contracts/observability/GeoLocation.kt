package com.farmerxential.agri.contracts.observability

/**
 * Where a request appeared to come from, as far as an IP address reveals it.
 *
 * Every field is nullable and [UNKNOWN] is a legitimate answer. A geolocation lookup is a guess
 * about a number, and an audit row that says nothing about location is worth more than one that
 * says something untrue.
 */
data class GeoLocation(
    val country: String? = null,
    val region: String? = null,
    val city: String? = null,
) {
    companion object {
        /** Nothing known — the provider was unreachable, refused, or had no answer. */
        val UNKNOWN = GeoLocation()
    }
}
