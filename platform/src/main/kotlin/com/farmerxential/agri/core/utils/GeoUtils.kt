package com.farmerxential.agri.core.utils

object GeoUtils {
    /**
     * Ray-casting point-in-polygon test. [polygon] is the boundary ring as (lat, lng) vertices;
     * returns false for a degenerate ring (< 3 vertices). Treats coordinates as planar, which is
     * accurate at farm scale — the same test the frontend FarmMapper runs, now authoritative on the
     * server so a "photo taken on the farm" claim can't be forged.
     */
    fun pointInPolygon(lat: Double, lng: Double, polygon: List<Pair<Double, Double>>): Boolean {
        if (polygon.size < 3) return false
        val x = lng
        val y = lat
        var inside = false
        var j = polygon.size - 1
        for (i in polygon.indices) {
            val (yi, xi) = polygon[i]   // (lat, lng)
            val (yj, xj) = polygon[j]
            if (((yi > y) != (yj > y)) && (x < (xj - xi) * (y - yi) / (yj - yi) + xi)) {
                inside = !inside
            }
            j = i
        }
        return inside
    }

    /**
     * Great-circle distance in metres.
     *
     * Haversine rather than the planar approximation [pointInPolygon] uses, because this one is
     * asked about distances between a photo and a phone that may be a state apart, where treating
     * a degree of longitude as a fixed length is wrong by hundreds of kilometres. A sphere is still
     * an approximation of the ellipsoid — good to about 0.5%, which at the scale any caller here
     * cares about is metres.
     */
    fun distanceMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val earthRadius = 6_371_008.8
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
            Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
            Math.sin(dLng / 2) * Math.sin(dLng / 2)
        return earthRadius * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
    }
}
