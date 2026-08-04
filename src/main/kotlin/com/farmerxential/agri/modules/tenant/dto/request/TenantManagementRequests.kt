package com.farmerxential.agri.modules.tenant.dto.request

import com.farmerxential.agri.core.enums.TenantStatus
import com.farmerxential.agri.core.enums.TenantType
import jakarta.validation.constraints.NotBlank

data class CreateTenantManageRequest(
    @field:NotBlank(message = "Name is required")
    val name: String,

    val slug: String? = null,
    val code: String? = null,
    val type: TenantType = TenantType.COMPANY
)

data class UpdateTenantManageRequest(
    val name: String? = null,
    val slug: String? = null,
    val type: TenantType? = null
)

data class UpdateTenantStatusRequest(
    val status: TenantStatus
)
