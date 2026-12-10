package com.farmerxential.agri.modules.tenant.dto.request

import com.farmerxential.agri.contracts.tenant.TenantType
import jakarta.validation.constraints.Email

data class UpdateTenantManageRequest(
    val name: String? = null,
    val slug: String? = null,
    val type: TenantType? = null,

    @field:Email(message = "Please enter a valid organisation email address")
    val email: String? = null,

    val location: String? = null
)
