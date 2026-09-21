package com.farmerxential.agri.cache

import com.fasterxml.jackson.module.kotlin.jacksonTypeRef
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
        val codec = mapCodec(jacksonTypeRef<Weather>(), mapper)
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

    /**
     * The same failure one level down, and the one a `Class` value type cannot avoid.
     *
     * Seven cached reads return a `List` — the regions, specialties, roles, permissions and modules
     * reference lists, the dashboard interventions, and the extension-worker report. Under the old
     * `Class<T>` port the best any of them could pass was `List::class.java`, the raw type: Jackson
     * had no element type, decoded each element as a LinkedHashMap, and the unchecked cast back to
     * `List<InterventionItem>` succeeded under erasure. The ClassCastException then surfaced
     * somewhere else entirely — in production it was `count { it.status == "completed" }` two call
     * frames away, blaming a use case that had nothing wrong with it.
     *
     * Only a cache HIT takes that path, so the first request after a restart always worked and the
     * second always failed.
     */
    @Test
    fun `a list value round-trips back as its element type, not LinkedHashMaps`() {
        val codec = mapCodec(jacksonTypeRef<List<Weather>>(), mapper)
        val values = listOf(
            Weather(
                latitude = 27.7,
                longitude = 85.3,
                temperatureC = 28.5,
                humidityPercent = 65.0,
                rainfallMm = 0.0,
                windSpeedKmh = 12.0,
                recordedAt = LocalDateTime.of(2026, 8, 17, 0, 59),
            ),
        )

        val decoded = codec.mapValueDecoder.decode(codec.mapValueEncoder.encode(values), null)

        // assertEquals alone would pass on a List of LinkedHashMaps in some Jackson configurations,
        // so assert the element type directly — that is the thing that broke.
        assertEquals(values, decoded)
        assertEquals(Weather::class.java, (decoded as List<*>).first()!!::class.java)
    }
}
