package com.farmerxential.agri.modules.tenant.dto.request

import com.farmerxential.agri.contracts.tenant.TenantType
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern

data class CreateTenantRequest(
    @field:NotBlank(message = "Name is required")
    val name: String,

    @field:NotBlank(message = "Slug is required")
    @field:Pattern(regexp = "^[a-z0-9-]+$", message = "Slug must contain only lowercase letters, numbers, and hyphens")
    val slug: String,

    // Optional short tenant code (leads user reference numbers). Omit to derive one from the slug.
    @field:Pattern(regexp = "^[A-Z0-9]{2,6}$", message = "Code must be 2-6 uppercase letters or digits")
    val code: String? = null,

    val type: TenantType = TenantType.COMPANY
)
