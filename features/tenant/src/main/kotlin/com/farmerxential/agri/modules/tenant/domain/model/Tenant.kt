package com.farmerxential.agri.modules.tenant.domain.model

import com.farmerxential.agri.contracts.tenant.TenantStatus
import com.farmerxential.agri.contracts.tenant.TenantType
import java.time.LocalDateTime
import java.util.UUID

data class Tenant(
    val id: UUID? = null,
    val name: String,
    val slug: String,
    val code: String,
    val status: TenantStatus = TenantStatus.ACTIVE,
    val type: TenantType = TenantType.COMPANY,
    /** Organisation contact address. Used as REPLY-TO on mail sent for this tenant, never as the
     *  envelope sender — see V30__tenant_contact_details.sql. */
    val email: String? = null,
    /** Free text: where the organisation operates. Not geocoded, and not used for tenant scoping. */
    val location: String? = null,
    val createdAt: LocalDateTime = LocalDateTime.now(),
    val updatedAt: LocalDateTime = LocalDateTime.now()
)
