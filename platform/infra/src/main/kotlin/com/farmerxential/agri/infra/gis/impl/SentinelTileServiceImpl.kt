package com.farmerxential.agri.infra.gis.impl

import com.farmerxential.agri.infra.gis.SentinelLayer
import com.farmerxential.agri.infra.gis.SentinelTileCacheRepository
import com.farmerxential.agri.infra.gis.SentinelTileRateLimiter
import com.farmerxential.agri.infra.gis.SentinelTileService
import com.farmerxential.agri.infra.gis.model.TileRender
import com.farmerxential.agri.shared.constants.HttpConstants
import io.github.resilience4j.kotlin.timelimiter.executeSuspendFunction
import io.github.resilience4j.timelimiter.TimeLimiterRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import org.springframework.util.LinkedMultiValueMap
import org.springframework.web.reactive.function.BodyInserters
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.awaitBody
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

@Component
class SentinelTileServiceImpl(
    private val webClientBuilder: WebClient.Builder,
    private val timeLimiterRegistry: TimeLimiterRegistry,
    private val tileCache: SentinelTileCacheRepository,
    private val rateLimiter: SentinelTileRateLimiter,
    @Value("\${external.sentinel.token-url:}") private val sentinelTokenUrl: String,
    @Value("\${external.sentinel.process-url:}") private val sentinelProcessUrl: String,
    @Value("\${external.sentinel.client-id:}") private val sentinelClientId: String,
    @Value("\${external.sentinel.client-secret:}") private val sentinelClientSecret: String
) : SentinelTileService {
    private val logger = LoggerFactory.getLogger(SentinelTileServiceImpl::class.java)
    private val webClient: WebClient by lazy { webClientBuilder.build() }

    private val tokenMutex = Mutex()
    @Volatile private var cachedToken: String? = null
    @Volatile private var tokenExpiryEpochMs: Long = 0

    // Single-flight: coalesces concurrent renders of the same tile onto one CDSE call. Detached from
    // the request scope so a client that navigates away doesn't cancel a render other viewers await.
    private val renderScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlightRenders = ConcurrentHashMap<String, Deferred<ByteArray>>()

    override val isConfigured: Boolean
        get() = sentinelTokenUrl.isNotBlank() && sentinelProcessUrl.isNotBlank() &&
            sentinelClientId.isNotBlank() && sentinelClientSecret.isNotBlank()

    override suspend fun renderTile(z: Int, x: Int, y: Int, layer: SentinelLayer, date: String?, userId: String): TileRender {
        if (!isConfigured) {
            logger.debug("[SENTINEL TILE] Not configured (external.sentinel.*); returning transparent tile")
            return TileRender(TRANSPARENT_PNG, cacheable = false)
        }

        if (z < MIN_ZOOM || z > MAX_ZOOM) return TileRender(TRANSPARENT_PNG, cacheable = false)

        val end = resolveEndDate(date)
        val dateKey = end.toString()
        val layerKey = layer.name.lowercase()

        tileCache.find(z, x, y, layerKey, dateKey)?.let { return TileRender(it, cacheable = true) }

        // Coalesce concurrent identical renders: the first caller does the slow, rate-limited, paid
        // CDSE render and populates the cache; everyone else awaits that same result.
        val key = "$z/$x/$y/$layerKey/$dateKey"
        val deferred = inFlightRenders.computeIfAbsent(key) {
            renderScope.async {
                try {
                    // Re-check: another in-flight request (or instance) may have cached it since our miss.
                    tileCache.find(z, x, y, layerKey, dateKey)?.let { return@async it }
                    if (!rateLimiter.tryAcquire(userId)) {
                        logger.debug("[SENTINEL TILE] rate-limited user=$userId z=$z x=$x y=$y; returning transparent tile")
                        return@async TRANSPARENT_PNG
                    }
                    val png = fetchTileFromSentinel(z, x, y, layer, end)
                    if (png.isNotEmpty()) tileCache.put(z, x, y, layerKey, dateKey, png)
                    png
                } finally {
                    inFlightRenders.remove(key)
                }
            }
        }

        return try {
            val png = deferred.await()
            TileRender(png, cacheable = png.isNotEmpty())
        } catch (e: Exception) {
            logger.warn("[SENTINEL TILE] render failed for z=$z x=$x y=$y layer=$layer: ${e.message}")
            TileRender(TRANSPARENT_PNG, cacheable = false)
        }
    }

    private suspend fun fetchTileFromSentinel(z: Int, x: Int, y: Int, layer: SentinelLayer, end: LocalDate): ByteArray {
        val (from, to) = timeRange(end)
        val bbox = tileBbox3857(z, x, y)
        val token = accessToken()
        return timeLimiterRegistry.timeLimiter("sentinel2-api").executeSuspendFunction {
            webClient.post()
                .uri(sentinelProcessUrl)
                .header(HttpConstants.AUTHORIZATION_HEADER, "${HttpConstants.BEARER_PREFIX}$token")
                .bodyValue(processRequest(bbox, from, to, evalscript(layer)))
                .retrieve()
                .awaitBody<ByteArray>()
        }
    }

    private suspend fun accessToken(): String {
        cachedToken?.let { if (System.currentTimeMillis() < tokenExpiryEpochMs) return it }
        return tokenMutex.withLock {
            cachedToken?.let { if (System.currentTimeMillis() < tokenExpiryEpochMs) return it }

            val form = LinkedMultiValueMap<String, String>().apply {
                add("grant_type", "client_credentials")
                add("client_id", sentinelClientId)
                add("client_secret", sentinelClientSecret)
            }
            val response = webClient.post()
                .uri(sentinelTokenUrl)
                .body(BodyInserters.fromFormData(form))
                .retrieve()
                .awaitBody<Map<String, Any>>()

            val token = response["access_token"] as? String
                ?: error("Sentinel Hub token response did not contain access_token")
            val expiresInSec = (response["expires_in"] as? Number)?.toLong() ?: 3600L
            cachedToken = token
            tokenExpiryEpochMs = System.currentTimeMillis() + (expiresInSec - 60L).coerceAtLeast(30L) * 1000L
            token
        }
    }

    private fun processRequest(bbox: List<Double>, from: String, to: String, evalscript: String): Map<String, Any> =
        mapOf(
            "input" to mapOf(
                "bounds" to mapOf(
                    "bbox" to bbox,
                    "properties" to mapOf("crs" to "http://www.opengis.net/def/crs/EPSG/0/3857")
                ),
                "data" to listOf(
                    mapOf(
                        "type" to "sentinel-2-l2a",
                        "dataFilter" to mapOf(
                            "maxCloudCoverage" to 30,
                            "mosaickingOrder" to "leastCC",
                            "timeRange" to mapOf("from" to from, "to" to to)
                        )
                    )
                )
            ),
            "output" to mapOf(
                "width" to 256,
                "height" to 256,
                "responses" to listOf(mapOf("identifier" to "default", "format" to mapOf("type" to "image/png")))
            ),
            "evalscript" to evalscript
        )

    private fun resolveEndDate(date: String?): LocalDate = when {
        date.isNullOrBlank() -> LocalDate.now()
        date.length == 7 -> YearMonth.parse(date).atEndOfMonth()
        else -> LocalDate.parse(date)
    }

    private fun timeRange(end: LocalDate): Pair<String, String> {
        val from = end.minusDays(30).atStartOfDay(ZoneOffset.UTC).toInstant().toString()
        val toInstant = end.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().minusSeconds(1)
        return from to toInstant.toString()
    }

    private fun evalscript(layer: SentinelLayer): String = when (layer) {
        SentinelLayer.TRUECOLOR -> TRUECOLOR_EVALSCRIPT
        SentinelLayer.NDVI -> NDVI_EVALSCRIPT
        SentinelLayer.NDWI -> NDWI_EVALSCRIPT
        SentinelLayer.FALSECOLOR -> FALSECOLOR_EVALSCRIPT
    }

    companion object {
        const val MIN_ZOOM = 10
        const val MAX_ZOOM = 22

        private const val ORIGIN_SHIFT = 20037508.342789244

        fun tileBbox3857(z: Int, x: Int, y: Int): List<Double> {
            val span = (2.0 * ORIGIN_SHIFT) / (1 shl z)
            val minX = -ORIGIN_SHIFT + x * span
            val maxX = -ORIGIN_SHIFT + (x + 1) * span
            val maxY = ORIGIN_SHIFT - y * span
            val minY = ORIGIN_SHIFT - (y + 1) * span
            return listOf(minX, minY, maxX, maxY)
        }

        private val TRANSPARENT_PNG: ByteArray = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg=="
        )

        private const val TRUECOLOR_EVALSCRIPT = """
            //VERSION=3
            function setup(){ return { input:["B04","B03","B02","dataMask"], output:{ bands:4 } }; }
            function evaluatePixel(s){ return [2.5*s.B04, 2.5*s.B03, 2.5*s.B02, s.dataMask]; }
        """

        private const val NDVI_EVALSCRIPT = """
            //VERSION=3
            function setup(){ return { input:["B04","B08","dataMask"], output:{ bands:4 } }; }
            const ramp = new ColorRampVisualizer([
              [-0.2, 0xD7191C], [0.0, 0xFDAE61], [0.2, 0xFFFFBF], [0.4, 0xA6D96A], [0.6, 0x1A9641]
            ]);
            function evaluatePixel(s){
              let ndvi = index(s.B08, s.B04);
              let c = ramp.process(ndvi);
              return [c[0], c[1], c[2], s.dataMask];
            }
        """

        private const val NDWI_EVALSCRIPT = """
            //VERSION=3
            function setup(){ return { input:["B03","B08","dataMask"], output:{ bands:4 } }; }
            const ramp = new ColorRampVisualizer([[-0.3, 0x8C510A], [0.0, 0xF6E8C3], [0.3, 0x01665E]]);
            function evaluatePixel(s){
              let c = ramp.process(index(s.B03, s.B08));
              return [c[0], c[1], c[2], s.dataMask];
            }
        """

        private const val FALSECOLOR_EVALSCRIPT = """
            //VERSION=3
            function setup(){ return { input:["B08","B04","B03","dataMask"], output:{ bands:4 } }; }
            function evaluatePixel(s){ return [2.5*s.B08, 2.5*s.B04, 2.5*s.B03, s.dataMask]; }
        """
    }
}
