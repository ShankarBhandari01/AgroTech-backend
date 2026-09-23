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
}
