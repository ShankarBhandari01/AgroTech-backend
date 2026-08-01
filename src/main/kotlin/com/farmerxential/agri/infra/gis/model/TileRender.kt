package com.farmerxential.agri.infra.gis.model

/**
 * The outcome of rendering one tile. [cacheable] is true only for real imagery (a fresh Process API
 * render or a cache hit) — transparent fallbacks (unconfigured / rate-limited / out-of-zoom / upstream
 * error) are marked false so the controller sends `no-store` and the browser retries them later
 * instead of pinning a blank tile in its HTTP cache for an hour.
 */
data class TileRender(
    val png: ByteArray,
    val cacheable: Boolean
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as TileRender

        if (cacheable != other.cacheable) return false
        if (!png.contentEquals(other.png)) return false

        return true
    }

    override fun hashCode(): Int {
        var result = cacheable.hashCode()
        result = 31 * result + png.contentHashCode()
        return result
    }
}
