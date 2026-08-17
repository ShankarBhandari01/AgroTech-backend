package com.farmerxential.agri.modules.dashboard.domain.usecase

import com.farmerxential.agri.infra.weather.ExternalWeatherApiClient
import com.farmerxential.agri.modules.dashboard.dto.response.TodayWeatherSummary
import com.farmerxential.agri.modules.dashboard.dto.response.WeatherRegionItem
import com.farmerxential.agri.modules.regions.domain.port.RegionRepositoryPort
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Component

@Component
class AdminDashboardWeatherTodayUseCase(
    private val weatherApiClient: ExternalWeatherApiClient,
    private val regionRepository: RegionRepositoryPort
) {
    // The weather grid/map overlay every region the dashboard shows (RegionsController.getRegions
    // returns all regions, and the map matches weather to markers by region), so this iterates all
    // regions rather than a single tenant one. Regions aren't tenant-scoped in the schema, so
    // tenantId isn't used here — kept only for a uniform use-case signature. Capped so a large
    // region table can't fan out into an unbounded burst of external Open-Meteo calls.
    @Suppress("UNUSED_PARAMETER")
    suspend fun execute(tenantId: String): TodayWeatherSummary {
        val regions = regionRepository.findAll().take(MAX_REGIONS).toList()

        if (regions.isEmpty()) {
            val snapshot = weatherApiClient.fetchExternalSoilAndWeather(DEFAULT_LATITUDE, DEFAULT_LONGITUDE)
            return TodayWeatherSummary(
                temperatureC = snapshot.temperatureC,
                condition = describeCondition(snapshot.rainfallMm),
                humidityPercent = snapshot.humidityPercent,
                rainfallMm = snapshot.rainfallMm
            )
        }

        // Fetch per-region concurrently — the client is already circuit-broken with a fallback, so a
        // slow/failing upstream degrades to cached values instead of blocking the whole grid.
        val items = coroutineScope {
            regions.map { region ->
                async {
                    val snapshot = weatherApiClient.fetchExternalSoilAndWeather(
                        region.latitude.toDouble(),
                        region.longitude.toDouble()
                    )
                    WeatherRegionItem(
                        regionId = region.id?.toString().orEmpty(),
                        regionName = region.name,
                        temperatureMin = snapshot.temperatureC - DIURNAL_BAND_C,
                        temperatureMax = snapshot.temperatureC + DIURNAL_BAND_C,
                        rainfallMm = snapshot.rainfallMm,
                        windSpeedKmh = snapshot.windSpeedKmh,
                        humidityPct = snapshot.humidityPercent
                    )
                }
            }.awaitAll()
        }

        val avgTemp = items.sumOf { (it.temperatureMin + it.temperatureMax) / 2 } / items.size
        val avgRain = items.sumOf { it.rainfallMm } / items.size
        val avgHumidity = items.sumOf { it.humidityPct } / items.size

        return TodayWeatherSummary(
            temperatureC = avgTemp,
            condition = describeCondition(avgRain),
            humidityPercent = avgHumidity,
            rainfallMm = avgRain,
            weather = items
        )
    }

    private fun describeCondition(rainfallMm: Double): String = when {
        rainfallMm > 10.0 -> "Rainy"
        rainfallMm > 0.5 -> "Light Showers"
        else -> "Partly Cloudy"
    }

    companion object {
        // Fallback coordinate (Kaduna grain belt) when no regions exist yet.
        private const val DEFAULT_LATITUDE = 10.52
        private const val DEFAULT_LONGITUDE = 7.44
        private const val MAX_REGIONS = 12
        // Open-Meteo gives one current reading; widen it into a small min/max band for display.
        private const val DIURNAL_BAND_C = 3.0
    }
}
