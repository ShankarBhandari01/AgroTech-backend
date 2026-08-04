package com.farmerxential.agri.modules.tenant.domain.model

import com.farmerxential.agri.core.enums.TenantStatus
import com.farmerxential.agri.core.enums.TenantType
import java.time.LocalDateTime
import java.util.UUID

data class Tenant(
    val id: UUID? = null,
    val name: String,
    val slug: String,
    val code: String,
    val status: TenantStatus = TenantStatus.ACTIVE,
    val type: TenantType = TenantType.COMPANY,
    val createdAt: LocalDateTime = LocalDateTime.now(),
    val updatedAt: LocalDateTime = LocalDateTime.now()
)
