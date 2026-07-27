package com.farmerxential.agri.weather

import com.farmerxential.agri.infra.weather.ExternalWeatherApiClient
import com.farmerxential.agri.modules.weather.domain.model.Weather
import com.farmerxential.agri.modules.weather.domain.port.WeatherRepositoryPort
import com.farmerxential.agri.modules.weather.domain.usecase.WeatherService
import com.farmerxential.agri.modules.weather.domain.usecase.WeatherServiceImpl
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID

class WeatherServiceTest {

    private lateinit var repository: WeatherRepositoryPort
    private lateinit var externalClient: ExternalWeatherApiClient
    private lateinit var service: WeatherService

    @BeforeEach
    fun setUp() {
        repository = mockk()
        externalClient = mockk()
        service = WeatherServiceImpl(repository, externalClient)
    }

    @Test
    fun `getLatestWeather returns live weather snapshot for coordinates`() = runTest {
        // Arrange
        val lat = 9.3265
        val lon = 12.3984
        val mockSnapshot = Weather(
            id = UUID.randomUUID(),
            latitude = lat,
            longitude = lon,
            temperatureC = 30.2,
            humidityPercent = 58.0,
            rainfallMm = 0.0,
            windSpeedKmh = 10.5,
            soilMoisturePercent = 42.0,
            soilTemperatureC = 24.0
        )

        coEvery { repository.findLatestByCoordinates(lat, lon) } returns mockSnapshot

        // Act
        val result = service.getLatestWeather(lat, lon)

        // Assert
        assertNotNull(result)
        assertEquals(30.2, result.temperatureC)
        assertEquals(42.0, result.soilMoisturePercent)
    }
}
