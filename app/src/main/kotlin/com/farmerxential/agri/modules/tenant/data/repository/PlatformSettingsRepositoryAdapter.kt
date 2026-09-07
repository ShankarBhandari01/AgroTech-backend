package com.farmerxential.agri.modules.tenant.data.repository

import com.farmerxential.agri.contracts.tenant.PlatformPolicy
import com.farmerxential.agri.modules.tenant.domain.model.PlatformSettings
import com.farmerxential.agri.modules.tenant.domain.port.PlatformSettingsRepositoryPort
import kotlinx.coroutines.reactive.awaitFirstOrNull
import org.slf4j.LoggerFactory
import org.springframework.r2dbc.core.DatabaseClient
import org.springframework.stereotype.Repository
import java.time.OffsetDateTime
import java.util.UUID

/**
 * DatabaseClient rather than a CoroutineCrudRepository: the table is a single enforced row keyed on
 * a constant, which Spring Data's id-based CRUD has no useful shape for.
 */
@Repository
class PlatformSettingsRepositoryAdapter(
    private val client: DatabaseClient
) : PlatformSettingsRepositoryPort, PlatformPolicy {

    private val logger = LoggerFactory.getLogger(PlatformSettingsRepositoryAdapter::class.java)

    override suspend fun get(): PlatformSettings =
        runCatching {
            client.sql(
                """
                SELECT photo_authenticity_enabled, updated_at, updated_by
                  FROM platform_settings LIMIT 1
                """.trimIndent()
            ).map { row ->
                PlatformSettings(
                    photoAuthenticityEnabled = row.get("photo_authenticity_enabled", java.lang.Boolean::class.java)
                        ?.booleanValue() ?: true,
                    updatedAt = row.get("updated_at", OffsetDateTime::class.java),
                    updatedBy = row.get("updated_by", UUID::class.java)
                )
            }.one().awaitFirstOrNull()
        }.onFailure {
            // Fail SAFE, not open: a settings read that errors must leave the fraud check running.
            logger.warn("Could not read platform_settings; falling back to defaults", it)
        }.getOrNull() ?: PlatformSettings()

    /** [PlatformPolicy]: what the upload path asks. Fails safe via [get]. */
    override suspend fun photoAuthenticityEnabled(): Boolean = get().photoAuthenticityEnabled

    override suspend fun setPhotoAuthenticityEnabled(enabled: Boolean, updatedBy: UUID?): PlatformSettings {
        var spec = client.sql(
            """
            UPDATE platform_settings
               SET photo_authenticity_enabled = :enabled,
                   updated_at = now(),
                   updated_by = :updatedBy
             WHERE singleton
            """.trimIndent()
        ).bind("enabled", enabled)
        spec = if (updatedBy != null) spec.bind("updatedBy", updatedBy)
               else spec.bindNull("updatedBy", UUID::class.java)
        spec.fetch().rowsUpdated().awaitFirstOrNull()
        return get()
    }
}
