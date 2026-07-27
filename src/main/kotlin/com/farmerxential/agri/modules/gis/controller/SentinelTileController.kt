package com.farmerxential.agri.modules.gis.controller

import com.farmerxential.agri.infra.gis.SentinelLayer
import com.farmerxential.agri.infra.gis.SentinelTileRateLimiter
import com.farmerxential.agri.infra.gis.SentinelTileService
import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.Duration

/**
 * XYZ tile endpoint that streams Sentinel-2 imagery to the interactive globe (Cesium). Each tile is
 * a 256x256 PNG rendered on demand from the CDSE Sentinel Hub Process API — see
 * docs/SENTINEL_GLOBE_PLAN.md and [SentinelTileService].
 *
 * The JWT is accepted from the `access_token` query param for this route (Cesium can't set an
 * Authorization header on imagery requests) — the same mechanism the notifications WebSocket uses;
 * see CookieOrHeaderBearerTokenResolver. Role-gated to match the rest of the admin dashboard.
 */
@RestController
@RequestMapping("/gis/sentinel")
@PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
class SentinelTileController(
    private val sentinelTileService: SentinelTileService,
    private val rateLimiter: SentinelTileRateLimiter
) {
    @GetMapping("/tiles/{z}/{x}/{y}.png", produces = [MediaType.IMAGE_PNG_VALUE])
    suspend fun tile(
        @PathVariable z: Int,
        @PathVariable x: Int,
        @PathVariable y: Int,
        @RequestParam(defaultValue = "truecolor") layer: String,
        @RequestParam(required = false) date: String?,
        @AuthenticationPrincipal jwt: Jwt?
    ): ResponseEntity<ByteArray> {
        // Per-user cap on processing-unit spend. Return 429 (not a transparent 200) so the browser
        // never caches a rate-limited blank tile as if it were real imagery.
        if (!rateLimiter.tryAcquire(jwt?.subject ?: "anonymous")) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .cacheControl(CacheControl.noStore())
                .build()
        }

        val png = sentinelTileService.renderTile(z, x, y, parseLayer(layer), date)
        return ResponseEntity.ok()
            .contentType(MediaType.IMAGE_PNG)
            // Immutable per z/x/y/layer/date; safe to cache and to front with a CDN later.
            .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic())
            .body(png)
    }

    private fun parseLayer(raw: String): SentinelLayer =
        runCatching { SentinelLayer.valueOf(raw.trim().uppercase()) }.getOrDefault(SentinelLayer.TRUECOLOR)
}
