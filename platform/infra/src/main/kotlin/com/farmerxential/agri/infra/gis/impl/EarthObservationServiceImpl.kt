package com.farmerxential.agri.infra.gis.impl

import com.farmerxential.agri.infra.gis.ChirpsRainfallMetrics
import com.farmerxential.agri.infra.gis.EarthObservationService
import com.farmerxential.agri.infra.gis.GdoDroughtMetrics
import com.farmerxential.agri.infra.gis.NasaPowerMetrics
import com.farmerxential.agri.infra.gis.Sentinel2SpectralMetrics
import com.farmerxential.agri.infra.gis.SoilGridsMetrics
import com.farmerxential.agri.shared.constants.HttpConstants
import io.github.resilience4j.bulkhead.annotation.Bulkhead
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker
import io.github.resilience4j.kotlin.timelimiter.executeSuspendFunction
import io.github.resilience4j.retry.annotation.Retry
import io.github.resilience4j.timelimiter.TimeLimiterRegistry
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import org.springframework.util.LinkedMultiValueMap
import org.springframework.web.reactive.function.BodyInserters
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.awaitBody
import java.time.LocalDate
import java.time.format.DateTimeFormatter



/**
 * Default [EarthObservationService]. `internal` so callers can only depend on the interface, not on
 * this WebClient/resilience4j-specific implementation.
 */
@Component
internal class EarthObservationServiceImpl(
    private val webClientBuilder: WebClient.Builder,
    private val timeLimiterRegistry: TimeLimiterRegistry,
    @Value("\${external.soilgrids.url:https://rest.isric.org/soilgrids/v2.0/properties/query}")
    private val soilGridsUrl: String,
    @Value("\${external.nasapower.url:https://power.larc.nasa.gov/api/temporal/daily/point}")
    private val nasaPowerUrl: String,
    @Value("\${external.chirps.url:}") private val chirpsUrl: String,
    @Value("\${external.gdo.url:}") private val gdoUrl: String,
    @Value("\${external.sentinel.token-url:}") private val sentinelTokenUrl: String,
    @Value("\${external.sentinel.process-url:}") private val sentinelProcessUrl: String,
    @Value("\${external.sentinel.client-id:}") private val sentinelClientId: String,
    @Value("\${external.sentinel.client-secret:}") private val sentinelClientSecret: String
) : EarthObservationService {

    private data class SoilGridsLayerResponse(val properties: SoilGridsProperties?)
    private data class SoilGridsProperties(val layers: List<SoilGridsLayer>?)
    private data class SoilGridsLayer(val name: String?, val depths: List<SoilGridsDepth>?)
    private data class SoilGridsDepth(val values: Map<String, Double>?)
    private data class NasaPowerResponse(val properties: NasaPowerProperties?)
    private data class NasaPowerProperties(val parameter: Map<String, Map<String, Double>>?)
    private val logger = LoggerFactory.getLogger(EarthObservationServiceImpl::class.java)
    private val webClient: WebClient by lazy { webClientBuilder.build() }

    @CircuitBreaker(name = "sentinel2-api")
    @Retry(name = "sentinel2-api")
    @Bulkhead(name = "sentinel2-api")
    override suspend fun fetchSentinel2VegetationIndices(lat: Double, lon: Double): Sentinel2SpectralMetrics {
        logger.info("[GIS API] Querying Sentinel-2 L2A Multispectral satellite imagery for ($lat, $lon)")
        return try {
            check(sentinelTokenUrl.isNotBlank() && sentinelClientId.isNotBlank() && sentinelClientSecret.isNotBlank()) {
                "Sentinel Hub credentials are not configured (external.sentinel.*)"
            }

            timeLimiterRegistry.timeLimiter("sentinel2-api").executeSuspendFunction {
                val tokenBody = LinkedMultiValueMap<String, String>().apply {
                    add("grant_type", "client_credentials")
                    add("client_id", sentinelClientId)
                    add("client_secret", sentinelClientSecret)
                }
                val tokenResponse = webClient.post()
                    .uri(sentinelTokenUrl)
                    .body(BodyInserters.fromFormData(tokenBody))
                    .retrieve()
                    .awaitBody<Map<String, Any>>()
                val accessToken = tokenResponse["access_token"] as? String
                    ?: error("Sentinel Hub token response did not contain access_token")

                val delta = 0.01
                val request = mapOf(
                    "input" to mapOf(
                        "bounds" to mapOf("bbox" to listOf(lon - delta, lat - delta, lon + delta, lat + delta)),
                        "data" to listOf(
                            mapOf(
                                "type" to "sentinel-2-l2a",
                                "dataFilter" to mapOf("maxCloudCoverage" to 20, "mosaickingOrder" to "leastCC")
                            )
                        )
                    ),
                    "output" to mapOf(
                        "width" to 1,
                        "height" to 1,
                        "responses" to listOf(mapOf("identifier" to "default", "format" to mapOf("type" to "image/tiff")))
                    ),
                    "evalscript" to SENTINEL_NDVI_EVALSCRIPT
                )

                webClient.post()
                    .uri(sentinelProcessUrl)
                    .header(HttpConstants.AUTHORIZATION_HEADER, "${HttpConstants.BEARER_PREFIX}$accessToken")
                    .bodyValue(request)
                    .retrieve()
                    .awaitBody<ByteArray>()

                // GeoTIFF raster decoding isn't implemented (needs a TIFF-parsing library); the
                // request round-trip above is real, but the returned pixel value is left
                // unparsed, same as upstream.
                Sentinel2SpectralMetrics(latitude = lat, longitude = lon, sensingDate = LocalDate.now().toString())
            }
        } catch (e: Exception) {
            sentinel2Fallback(lat, lon, e)
        }
    }

    private fun sentinel2Fallback(lat: Double, lon: Double, ex: Throwable): Sentinel2SpectralMetrics {
        logger.warn("Sentinel-2 API unavailable for ($lat, $lon): ${ex.message}")
        return Sentinel2SpectralMetrics(latitude = lat, longitude = lon)
    }

    @CircuitBreaker(name = "chirps-api")
    @Retry(name = "chirps-api")
    @Bulkhead(name = "chirps-api")
    override suspend fun fetchChirpsRainfall(lat: Double, lon: Double): ChirpsRainfallMetrics {
        logger.info("[GIS API] Querying CHIRPS high-res daily precipitation telemetry for ($lat, $lon)")
        return try {
            check(chirpsUrl.isNotBlank()) { "CHIRPS endpoint is not configured (external.chirps.url)" }

            val response = timeLimiterRegistry.timeLimiter("chirps-api").executeSuspendFunction {
                webClient.get()
                    .uri("$chirpsUrl?lat=$lat&lon=$lon")
                    .retrieve()
                    .awaitBody<Map<String, Any>>()
            }

            ChirpsRainfallMetrics(
                latitude = lat,
                longitude = lon,
                dailyRainfallMm = (response["dailyRainfallMm"] as? Number)?.toDouble(),
                monthlyAccumulatedMm = (response["monthlyAccumulatedMm"] as? Number)?.toDouble(),
                anomalyPercent = (response["anomalyPercent"] as? Number)?.toDouble()
            )
        } catch (e: Exception) {
            chirpsFallback(lat, lon, e)
        }
    }

    private fun chirpsFallback(lat: Double, lon: Double, ex: Throwable): ChirpsRainfallMetrics {
        logger.warn("CHIRPS API unavailable for ($lat, $lon): ${ex.message}")
        return ChirpsRainfallMetrics(latitude = lat, longitude = lon)
    }

    @CircuitBreaker(name = "soilgrids-api")
    @Retry(name = "soilgrids-api")
    @Bulkhead(name = "soilgrids-api")
    override suspend fun fetchSoilGridsProfile(lat: Double, lon: Double): SoilGridsMetrics {
        logger.info("[GIS API] Querying ISRIC SoilGrids 250m soil taxonomy for ($lat, $lon)")
        return try {
            val uri = "$soilGridsUrl?lon=$lon&lat=$lat" +
                "&property=phh2o&property=nitrogen&property=soc&property=clay&property=sand&property=silt" +
                "&depth=0-5cm&value=mean"

            val response = timeLimiterRegistry.timeLimiter("soilgrids-api").executeSuspendFunction {
                webClient.get().uri(uri).retrieve().awaitBody<SoilGridsLayerResponse>()
            }

            fun extract(propertyName: String): Double? {
                val layer = response.properties?.layers?.firstOrNull { it.name == propertyName }
                return layer?.depths?.firstOrNull()?.values?.get("mean")
            }

            SoilGridsMetrics(
                latitude = lat,
                longitude = lon,
                phWater = extract("phh2o"),
                nitrogenGkg = extract("nitrogen"),
                organicCarbonGkg = extract("soc"),
                clayContentPercent = extract("clay"),
                sandContentPercent = extract("sand"),
                siltContentPercent = extract("silt")
            )
        } catch (e: Exception) {
            soilGridsFallback(lat, lon, e)
        }
    }

    private fun soilGridsFallback(lat: Double, lon: Double, ex: Throwable): SoilGridsMetrics {
        logger.warn("SoilGrids API unavailable for ($lat, $lon): ${ex.message}")
        return SoilGridsMetrics(latitude = lat, longitude = lon)
    }

    @CircuitBreaker(name = "gdo-api")
    @Retry(name = "gdo-api")
    @Bulkhead(name = "gdo-api")
    override suspend fun fetchGdoDroughtIndicators(lat: Double, lon: Double): GdoDroughtMetrics {
        logger.info("[GIS API] Querying Copernicus Global Drought Observatory (GDO) metrics for ($lat, $lon)")
        return try {
            check(gdoUrl.isNotBlank()) { "GDO endpoint is not configured (external.gdo.url)" }

            val response = timeLimiterRegistry.timeLimiter("gdo-api").executeSuspendFunction {
                webClient.get()
                    .uri("$gdoUrl?lat=$lat&lon=$lon")
                    .retrieve()
                    .awaitBody<Map<String, Any>>()
            }

            GdoDroughtMetrics(
                latitude = lat,
                longitude = lon,
                droughtRiskIndex = (response["droughtRiskIndex"] as? Number)?.toDouble(),
                soilWaterDeficitIndex = (response["soilWaterDeficitIndex"] as? Number)?.toDouble(),
                warningLevel = response["warningLevel"] as? String
            )
        } catch (e: Exception) {
            gdoFallback(lat, lon, e)
        }
    }

    private fun gdoFallback(lat: Double, lon: Double, ex: Throwable): GdoDroughtMetrics {
        logger.warn("GDO API unavailable for ($lat, $lon): ${ex.message}")
        return GdoDroughtMetrics(latitude = lat, longitude = lon)
    }

    @CircuitBreaker(name = "nasapower-api")
    @Retry(name = "nasapower-api")
    @Bulkhead(name = "nasapower-api")
    override suspend fun fetchNasaPowerAgroclimatology(lat: Double, lon: Double): NasaPowerMetrics {
        logger.info("[GIS API] Querying NASA POWER solar radiation & surface meteorology for ($lat, $lon)")
        return try {
            val end = LocalDate.now()
            val start = end.minusDays(30)
            val fmt = DateTimeFormatter.BASIC_ISO_DATE

            val response = timeLimiterRegistry.timeLimiter("nasapower-api").executeSuspendFunction {
                webClient.get()
                    .uri(
                        "$nasaPowerUrl?parameters=T2M_MAX,T2M_MIN,RH2M,ALLSKY_SFC_SW_DWN" +
                            "&community=AG&latitude=$lat&longitude=$lon" +
                            "&start=${start.format(fmt)}&end=${end.format(fmt)}&format=JSON"
                    )
                    .retrieve()
                    .awaitBody<NasaPowerResponse>()
            }

            fun latest(paramName: String): Double? {
                val series = response.properties?.parameter?.get(paramName) ?: return null
                return series.entries.maxByOrNull { it.key }?.value
            }

            NasaPowerMetrics(
                latitude = lat,
                longitude = lon,
                solarRadiationKwhM2 = latest("ALLSKY_SFC_SW_DWN"),
                relativeHumidity2m = latest("RH2M"),
                temperatureMaxC = latest("T2M_MAX"),
                temperatureMinC = latest("T2M_MIN")
            )
        } catch (e: Exception) {
            nasaPowerFallback(lat, lon, e)
        }
    }

    private fun nasaPowerFallback(lat: Double, lon: Double, ex: Throwable): NasaPowerMetrics {
        logger.warn("NASA POWER API unavailable for ($lat, $lon): ${ex.message}")
        return NasaPowerMetrics(latitude = lat, longitude = lon)
    }

    companion object {
        private const val SENTINEL_NDVI_EVALSCRIPT = """
            //VERSION=3
            function setup(){
              return { input: ["B04", "B08"], output: { bands: 1, sampleType: "FLOAT32" } };
            }
            function evaluatePixel(sample){
              let ndvi = (sample.B08 - sample.B04) / (sample.B08 + sample.B04);
              return [ndvi];
            }
        """
    }
}
