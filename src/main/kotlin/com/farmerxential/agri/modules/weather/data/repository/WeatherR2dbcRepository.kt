package com.farmerxential.agri.modules.weather.data.repository

import com.farmerxential.agri.modules.weather.data.entity.WeatherSnapshotEntity
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface WeatherR2dbcRepository : CoroutineCrudRepository<WeatherSnapshotEntity, UUID> {

    @Query("""
        SELECT * FROM weather_snapshots 
        WHERE latitude = :lat AND longitude = :lon 
        ORDER BY recorded_at DESC LIMIT 1
    """)
    suspend fun findLatestByCoordinates(lat: Double, lon: Double): WeatherSnapshotEntity?
}
