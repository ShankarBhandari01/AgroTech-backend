package com.farmerxential.agri.contracts.tenant

import com.farmerxential.agri.contracts.tenant.TenantStatus
import java.util.UUID

data class TenantBrief(
    val id: UUID,
    val code: String,
    val status: TenantStatus,
    /** The organisation's display name and reply-to, used as the sender identity on its messages. */
    val name: String? = null,
    val email: String? = null,
)
