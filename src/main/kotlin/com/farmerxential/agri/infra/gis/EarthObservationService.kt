package com.farmerxential.agri.infra.gis

// ---- Public earth-observation metric models (the abstraction's return types) ----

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

/**
 * Abstraction over the external earth-observation / geospatial data providers (Sentinel-2, CHIRPS,
 * SoilGrids, GDO, NASA POWER). Callers depend on this interface, never on a concrete client — new
 * providers can be added, or an implementation swapped, without touching consumers (DIP + OCP).
 * The concrete [com.farmerxential.agri.infra.gis.impl.EarthObservationServiceImpl] is the only
 * implementation today and is kept package-hidden (`internal`).
 */
interface EarthObservationService {
    suspend fun fetchSentinel2VegetationIndices(lat: Double, lon: Double): Sentinel2SpectralMetrics
    suspend fun fetchChirpsRainfall(lat: Double, lon: Double): ChirpsRainfallMetrics
    suspend fun fetchSoilGridsProfile(lat: Double, lon: Double): SoilGridsMetrics
    suspend fun fetchGdoDroughtIndicators(lat: Double, lon: Double): GdoDroughtMetrics
    suspend fun fetchNasaPowerAgroclimatology(lat: Double, lon: Double): NasaPowerMetrics
}
