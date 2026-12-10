package com.farmerxential.agri.modules.tenant.domain.model

import java.time.OffsetDateTime
import java.util.UUID

/**
 * Settings that apply to the whole platform rather than to one organisation.
 *
 * The distinction is not cosmetic. [photoAuthenticityEnabled] is a fraud control: if it lived in
 * tenant_settings, the organisation whose staff were reusing photographs would be the one able to
 * switch the detection off.
 */
data class PlatformSettings(
    /** Whether uploads are fingerprinted and checked for reuse across farmers. */
    val photoAuthenticityEnabled: Boolean = true,
    val updatedAt: OffsetDateTime? = null,
    val updatedBy: UUID? = null
)
