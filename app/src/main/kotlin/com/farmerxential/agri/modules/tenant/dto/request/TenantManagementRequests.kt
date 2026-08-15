package com.farmerxential.agri.modules.tenant.dto.request

import com.farmerxential.agri.contracts.tenant.TenantStatus
import com.farmerxential.agri.contracts.tenant.TenantType
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank

data class CreateTenantManageRequest(
    @field:NotBlank(message = "Name is required")
    val name: String,

    val slug: String? = null,
    val code: String? = null,
    val type: TenantType = TenantType.COMPANY,

    /** Organisation contact address — becomes the Reply-To on mail sent for this tenant. */
    @field:Email(message = "Please enter a valid organisation email address")
    val email: String? = null,

    val location: String? = null
)

data class UpdateTenantManageRequest(
    val name: String? = null,
    val slug: String? = null,
    val type: TenantType? = null,

    @field:Email(message = "Please enter a valid organisation email address")
    val email: String? = null,

    val location: String? = null
)

data class UpdateTenantStatusRequest(
    val status: TenantStatus
)
