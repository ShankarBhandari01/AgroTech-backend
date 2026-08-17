package com.farmerxential.agri.cache

import com.farmerxential.agri.contracts.weather.Weather
import com.farmerxential.agri.infra.redis.mapCodec
import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

/**
 * The bug this pins: with the wrong `TypedJsonJacksonCodec` overload the map value decoder is
 * untyped, so a cached value comes back a `LinkedHashMap` and the caller's cast throws. That is
 * exactly the encode/decode pair `RMapCache` uses, so no Redis is needed to catch it.
 */
class MapCodecTest {

    private val mapper = ObjectMapper().findAndRegisterModules()

    @Test
    fun `a map value round-trips back as its own type, not a LinkedHashMap`() {
        val codec = mapCodec(Weather::class.java, mapper)
        val weather = Weather(
            latitude = 27.7,
            longitude = 85.3,
            temperatureC = 28.5,
            humidityPercent = 65.0,
            rainfallMm = 0.0,
            windSpeedKmh = 12.0,
            recordedAt = LocalDateTime.of(2026, 8, 17, 0, 59),
        )

        val decoded = codec.mapValueDecoder.decode(codec.mapValueEncoder.encode(weather), null)

        assertEquals(weather, decoded)
    }
}
