package com.farmerxential.agri.modules.tenant.dto.request

/**
 * Nullable so a caller can send only the switch it means to change. A missing field leaves the
 * current value alone rather than resetting it to a default the client never chose.
 */
data class UpdatePlatformSettingsRequest(
    val photoAuthenticityEnabled: Boolean? = null
)
