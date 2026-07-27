package com.farmerxential.agri.modules.weather.domain.port

import com.farmerxential.agri.modules.weather.domain.model.Weather

interface WeatherRepositoryPort {
    suspend fun findLatestByCoordinates(lat: Double, lon: Double): Weather?
    suspend fun save(weather: Weather): Weather
}
