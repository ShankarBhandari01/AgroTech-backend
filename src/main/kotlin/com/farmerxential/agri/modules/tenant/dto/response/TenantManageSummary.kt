package com.farmerxential.agri.modules.tenant.dto.response

import com.farmerxential.agri.core.enums.TenantStatus
import com.farmerxential.agri.core.enums.TenantType
import java.time.LocalDateTime
import java.util.UUID

data class TenantManageSummary(
    val id: UUID,
    val name: String,
    val slug: String,
    val code: String,
    val status: TenantStatus,
    val type: TenantType,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime,
    val usersCount: Long
)
