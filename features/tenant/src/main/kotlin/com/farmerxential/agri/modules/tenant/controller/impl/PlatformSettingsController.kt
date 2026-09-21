package com.farmerxential.agri.modules.tenant.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.observability.AuditRecorder
import com.farmerxential.agri.core.security.CurrentUserContext
import com.farmerxential.agri.modules.tenant.controller.PlatformSettingsApi
import com.farmerxential.agri.modules.tenant.domain.model.PlatformSettings
import com.farmerxential.agri.modules.tenant.domain.port.PlatformSettingsRepositoryPort
import com.farmerxential.agri.modules.tenant.dto.request.UpdatePlatformSettingsRequest
import org.springframework.web.bind.annotation.RestController

@RestController
class PlatformSettingsController(
    private val settings: PlatformSettingsRepositoryPort,
    private val auditRecorder: AuditRecorder
) : PlatformSettingsApi {

    override suspend fun get(): ApiResponse<PlatformSettings> =
        ApiResponse(success = true, message = "Platform settings retrieved", data = settings.get())

    override suspend fun update(request: UpdatePlatformSettingsRequest): ApiResponse<PlatformSettings> {
        val actor = CurrentUserContext.getOrNull()?.userId
        val before = settings.get()

        val updated = request.photoAuthenticityEnabled
            ?.takeIf { it != before.photoAuthenticityEnabled }
            ?.let { settings.setPhotoAuthenticityEnabled(it, actor) }
            ?: before

        // Switching a fraud control off is exactly the action somebody comes to the audit log to
        // find, so it is recorded even though nothing about a tenant changed.
        if (updated.photoAuthenticityEnabled != before.photoAuthenticityEnabled) {
            runCatching {
                auditRecorder.recordChange(
                    entityType = "platform_settings",
                    entityLabel = "Platform settings",
                    actionType = "SETTINGS_CHANGE",
                    resourceId = null,
                    changes = "photoAuthenticityEnabled: ${before.photoAuthenticityEnabled} -> " +
                        "${updated.photoAuthenticityEnabled}"
                )
            }
        }

        return ApiResponse(success = true, message = "Platform settings updated", data = updated)
    }
}
