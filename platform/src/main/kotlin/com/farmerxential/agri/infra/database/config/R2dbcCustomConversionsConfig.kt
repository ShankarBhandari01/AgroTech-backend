package com.farmerxential.agri.infra.database.config

import com.farmerxential.agri.contracts.tenant.TenantStatus
import com.farmerxential.agri.contracts.tenant.TenantType
import io.r2dbc.postgresql.PostgresqlConnectionFactoryProvider
import io.r2dbc.postgresql.codec.EnumCodec
import io.r2dbc.postgresql.extension.Extension
import org.springframework.boot.autoconfigure.r2dbc.ConnectionFactoryOptionsBuilderCustomizer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/**
 * NOTE on jsonb columns (farmer_predictions.input/result, farmer_profiles.crops, etc.): do NOT
 * register a global Converter<String, Json> here. Spring Data R2DBC resolves parameter-binding
 * conversions purely by Java type with no column context, so a blanket String->Json converter
 * gets applied to EVERY String query parameter app-wide (findBySlug, findByEmail, ...), not just
 * jsonb-mapped fields — Postgres then rejects those queries with "operator does not exist:
 * character varying = jsonb". The correct fix is for jsonb-backed entity fields to use
 * io.r2dbc.postgresql.codec.Json directly as their Kotlin type (r2dbc-postgresql decodes/encodes
 * that type natively, no custom conversion needed), converting to/from String only at the
 * service-layer boundary via Json.of(...)/'.asString()'.
 */
@Configuration
class R2dbcCustomConversionsConfig {

    /**
     * Binds Postgres's native tenant_status/tenant_type enum columns to the Kotlin TenantStatus/
     * TenantType enums, both ways. Without this, reading a row with an enum column throws (r2dbc-
     * postgresql has no built-in mapping for custom Postgres enum types), and writing one fails to
     * bind. Unlike a CustomConversions-based converter, EnumCodec is keyed by the exact Postgres
     * type name (not just the Java source type), so it can't leak into unrelated queries the way
     * a blanket String converter would. This customizes the ConnectionFactoryOptions Spring Boot
     * already builds from spring.r2dbc.* — it does not replace the autoconfigured (pooled)
     * ConnectionFactory bean.
     */
    @Bean
    fun postgresEnumCodecCustomizer(): ConnectionFactoryOptionsBuilderCustomizer {
        return ConnectionFactoryOptionsBuilderCustomizer { builder ->
            val enumCodecRegistrar = EnumCodec.builder()
                .withEnum("tenant_status", TenantStatus::class.java)
                .withEnum("tenant_type", TenantType::class.java)
                .build()
            builder.option(PostgresqlConnectionFactoryProvider.EXTENSIONS, listOf<Extension>(enumCodecRegistrar))
        }
    }
}
