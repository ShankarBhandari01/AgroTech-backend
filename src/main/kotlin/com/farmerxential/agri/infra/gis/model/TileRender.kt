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
)
