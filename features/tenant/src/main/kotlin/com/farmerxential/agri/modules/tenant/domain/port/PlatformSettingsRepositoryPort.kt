package com.farmerxential.agri.modules.tenant.domain.port

import com.farmerxential.agri.modules.tenant.domain.model.PlatformSettings
import java.util.UUID

/** The single platform_settings row. */
interface PlatformSettingsRepositoryPort {
    /**
     * The current settings, or the defaults if the row is somehow absent.
     *
     * Never null: the upload path asks this on every promote, and "could not read the settings" must
     * not become "skip the fraud check". Absence means defaults, and the default is enabled.
     */
    suspend fun get(): PlatformSettings

    suspend fun setPhotoAuthenticityEnabled(enabled: Boolean, updatedBy: UUID?): PlatformSettings
}
