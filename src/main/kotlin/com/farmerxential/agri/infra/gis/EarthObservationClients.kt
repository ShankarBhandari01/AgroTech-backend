package com.farmerxential.agri.infra.gis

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

// 1. Sentinel-2 Multispectral Satellite Spectral Data
data class Sentinel2SpectralMetrics(
    val latitude: Double,
    val longitude: Double,
    val ndvi: Double? = null,
    val evi: Double? = null,
    val ndwi: Double? = null,
    val cloudCoverPercent: Double? = null,
    val sensingDate: String? = null
)

// 2. CHIRPS High-Resolution Daily Rainfall Telemetry
data class ChirpsRainfallMetrics(
    val latitude: Double,
    val longitude: Double,
    val dailyRainfallMm: Double? = null,
    val monthlyAccumulatedMm: Double? = null,
    val anomalyPercent: Double? = null
)

// 3. ISRIC SoilGrids 250m Resolution Soil Properties
data class SoilGridsMetrics(
    val latitude: Double,
    val longitude: Double,
    val clayContentPercent: Double? = null,
    val sandContentPercent: Double? = null,
    val siltContentPercent: Double? = null,
    val organicCarbonGkg: Double? = null,
    val phWater: Double? = null,
    val nitrogenGkg: Double? = null
)

// 4. GDO Global Drought Observatory Indicators
data class GdoDroughtMetrics(
    val latitude: Double,
    val longitude: Double,
    val droughtRiskIndex: Double? = null,
    val soilWaterDeficitIndex: Double? = null,
    val warningLevel: String? = null
)

// 5. NASA POWER Solar Radiation & Agroclimatology
data class NasaPowerMetrics(
    val latitude: Double,
    val longitude: Double,
    val solarRadiationKwhM2: Double? = null,
    val relativeHumidity2m: Double? = null,
    val temperatureMaxC: Double? = null,
    val temperatureMinC: Double? = null
)

private data class SoilGridsLayerResponse(val properties: SoilGridsProperties?)
private data class SoilGridsProperties(val layers: List<SoilGridsLayer>?)
private data class SoilGridsLayer(val name: String?, val depths: List<SoilGridsDepth>?)
private data class SoilGridsDepth(val values: Map<String, Double>?)

private data class NasaPowerResponse(val properties: NasaPowerProperties?)
private data class NasaPowerProperties(val parameter: Map<String, Map<String, Double>>?)

@Component
class EarthObservationService(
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
) {
    private val logger = LoggerFactory.getLogger(EarthObservationService::class.java)
    private val webClient: WebClient by lazy { webClientBuilder.build() }

    // See FastApiMlClient for why @TimeLimiter (the annotation) doesn't work on suspend
    // functions — the timeout is applied programmatically instead, via the same
    // application.yml-configured TimeLimiter instance per external API. Here it wraps the whole
    // token-then-process round trip, since both requests together are one logical operation from
    // the caller's perspective.
    //
    // No `fallbackMethod=` — see FastApiMlClient's predictFarmer for why resilience4j-spring6 can
    // never resolve a fallback needing the original call's own arguments (lat/lon here) against a
    // suspend original method. Every fallback below is invoked directly from a catch block instead
    // (none of these methods previously had a try/catch at all — they relied entirely on the
    // annotation, so exceptions here didn't just skip the nice fallback response, they propagated
    // raw all the way to the caller).
    @CircuitBreaker(name = "sentinel2-api")
    @Retry(name = "sentinel2-api")
    @Bulkhead(name = "sentinel2-api")
    suspend fun fetchSentinel2VegetationIndices(lat: Double, lon: Double): Sentinel2SpectralMetrics {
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

    fun sentinel2Fallback(lat: Double, lon: Double, ex: Throwable): Sentinel2SpectralMetrics {
        logger.warn("Sentinel-2 API unavailable for ($lat, $lon): ${ex.message}")
        return Sentinel2SpectralMetrics(latitude = lat, longitude = lon)
    }

    @CircuitBreaker(name = "chirps-api")
    @Retry(name = "chirps-api")
    @Bulkhead(name = "chirps-api")
    suspend fun fetchChirpsRainfall(lat: Double, lon: Double): ChirpsRainfallMetrics {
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

    fun chirpsFallback(lat: Double, lon: Double, ex: Throwable): ChirpsRainfallMetrics {
        logger.warn("CHIRPS API unavailable for ($lat, $lon): ${ex.message}")
        return ChirpsRainfallMetrics(latitude = lat, longitude = lon)
    }

    @CircuitBreaker(name = "soilgrids-api")
    @Retry(name = "soilgrids-api")
    @Bulkhead(name = "soilgrids-api")
    suspend fun fetchSoilGridsProfile(lat: Double, lon: Double): SoilGridsMetrics {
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

    fun soilGridsFallback(lat: Double, lon: Double, ex: Throwable): SoilGridsMetrics {
        logger.warn("SoilGrids API unavailable for ($lat, $lon): ${ex.message}")
        return SoilGridsMetrics(latitude = lat, longitude = lon)
    }

    @CircuitBreaker(name = "gdo-api")
    @Retry(name = "gdo-api")
    @Bulkhead(name = "gdo-api")
    suspend fun fetchGdoDroughtIndicators(lat: Double, lon: Double): GdoDroughtMetrics {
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

    fun gdoFallback(lat: Double, lon: Double, ex: Throwable): GdoDroughtMetrics {
        logger.warn("GDO API unavailable for ($lat, $lon): ${ex.message}")
        return GdoDroughtMetrics(latitude = lat, longitude = lon)
    }

    @CircuitBreaker(name = "nasapower-api")
    @Retry(name = "nasapower-api")
    @Bulkhead(name = "nasapower-api")
    suspend fun fetchNasaPowerAgroclimatology(lat: Double, lon: Double): NasaPowerMetrics {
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

    fun nasaPowerFallback(lat: Double, lon: Double, ex: Throwable): NasaPowerMetrics {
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
