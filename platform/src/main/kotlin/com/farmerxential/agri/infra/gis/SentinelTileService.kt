package com.farmerxential.agri.infra.gis

import com.farmerxential.agri.infra.gis.model.TileRender

/**
 * Interface contract for Sentinel-2 tile rendering services.
 */
interface SentinelTileService {
    val isConfigured: Boolean
    suspend fun renderTile(z: Int, x: Int, y: Int, layer: SentinelLayer, date: String?, userId: String): TileRender
}
