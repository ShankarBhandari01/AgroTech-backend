package com.farmerxential.agri.modules.gis.controller.impl

import com.farmerxential.agri.infra.gis.SentinelLayer
import com.farmerxential.agri.infra.gis.SentinelTileService
import com.farmerxential.agri.modules.gis.controller.SentinelTileApi
import org.springframework.http.CacheControl
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.Duration

@RestController
class SentinelTileController(
    private val sentinelTileService: SentinelTileService
) : SentinelTileApi {

    override suspend fun tile(
        @PathVariable z: Int,
        @PathVariable x: Int,
        @PathVariable y: Int,
        @RequestParam(defaultValue = "truecolor") layer: String,
        @RequestParam(required = false) date: String?,
        @AuthenticationPrincipal jwt: Jwt?
    ): ResponseEntity<ByteArray> {
        val render = sentinelTileService.renderTile(z, x, y, parseLayer(layer), date, jwt?.subject ?: "anonymous")

        val cacheControl = if (render.cacheable) {
            CacheControl.maxAge(Duration.ofHours(24)).cachePublic().immutable()
        } else {
            CacheControl.noStore()
        }
        return ResponseEntity.ok()
            .contentType(MediaType.IMAGE_PNG)
            .cacheControl(cacheControl)
            .body(render.png)
    }

    private fun parseLayer(raw: String): SentinelLayer =
        runCatching { SentinelLayer.valueOf(raw.trim().uppercase()) }.getOrDefault(SentinelLayer.TRUECOLOR)
}
