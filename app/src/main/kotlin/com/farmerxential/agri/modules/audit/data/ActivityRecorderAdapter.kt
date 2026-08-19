package com.farmerxential.agri.modules.audit.data

import com.farmerxential.agri.contracts.observability.ActivityRecorder
import com.farmerxential.agri.modules.audit.domain.usecase.AuditLogService
import com.farmerxential.agri.modules.audit.dto.request.CreateAuditLogRequest
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * The one place the foundation's [ActivityRecorder] port meets the audit feature that stores rows.
 *
 * Foundation code — `AuditLogWebFilter`, and services recording their own richer entries — writes
 * through the port and never names this module. That direction is what lets a WebFilter live beside
 * RateLimitingWebFilter and TelemetryFilter in `core/filter` while the table, repository, entity,
 * migrations and row-security policy stay in the feature that owns them.
 *
 * The adapter itself is deliberately thin: it translates the port's primitives into the module's
 * own request type and delegates. Anything cleverer here would be logic living outside the service
 * that is supposed to hold it.
 */
@Component
class ActivityRecorderAdapter(private val auditLogService: AuditLogService) : ActivityRecorder {

    override suspend fun record(
        tenantId: String,
        userId: UUID?,
        action: String,
        resource: String,
        resourceId: String?,
        status: String,
        ipAddress: String?,
        userAgent: String?,
        actionType: String?,
        entityType: String?,
        entityLabel: String?,
        changes: String?,
        deviceType: String?,
        osName: String?,
        browserName: String?,
        geoCountry: String?,
        geoRegion: String?,
        geoCity: String?,
    ) {
        auditLogService.recordLog(
            tenantId,
            CreateAuditLogRequest(
                userId = userId,
                action = action,
                resource = resource,
                resourceId = resourceId,
                status = status,
                ipAddress = ipAddress,
                userAgent = userAgent,
                actionType = actionType,
                entityType = entityType,
                entityLabel = entityLabel,
                changes = changes,
                deviceType = deviceType,
                osName = osName,
                browserName = browserName,
                geoCountry = geoCountry,
                geoRegion = geoRegion,
                geoCity = geoCity,
            ),
        )
    }
}
