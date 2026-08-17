package com.farmerxential.agri.infra.gis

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
