package com.farmerxential.agri.infra.gis

import com.farmerxential.agri.infra.gis.model.TileRender

/** The Sentinel-2 raster layers the tile endpoint can render, each backed by its own evalscript. */
enum class SentinelLayer { TRUECOLOR, NDVI, NDWI, FALSECOLOR }

/**
 * Interface contract for Sentinel-2 tile rendering services.
 */
interface SentinelTileService {
    val isConfigured: Boolean
    suspend fun renderTile(z: Int, x: Int, y: Int, layer: SentinelLayer, date: String?, userId: String): TileRender
}
