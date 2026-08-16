package com.farmerxential.agri.infra.database.config

import com.fasterxml.jackson.core.JsonGenerator
import com.fasterxml.jackson.databind.SerializerProvider
import com.fasterxml.jackson.databind.module.SimpleModule
import com.fasterxml.jackson.databind.ser.std.StdSerializer
import io.r2dbc.postgresql.codec.Json
import org.springframework.stereotype.Component

/**
 * Entities map jsonb columns as io.r2dbc.postgresql.codec.Json (see R2dbcCustomConversionsConfig
 * for why plain String is unsafe here). Jackson has no idea how to serialize that type by
 * default — this embeds it as raw JSON in API responses instead of an empty/broken object.
 * Spring Boot auto-registers any Module bean with the primary ObjectMapper.
 */
@Component
class R2dbcJsonJacksonModule : SimpleModule() {
    init {
        addSerializer(JsonSerializer())
    }

    private class JsonSerializer : StdSerializer<Json>(Json::class.java) {
        override fun serialize(value: Json, gen: JsonGenerator, provider: SerializerProvider) {
            gen.writeRawValue(value.asString())
        }
    }
}
