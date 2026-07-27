package com.farmerxential.agri.modules.tenant.dto.request

import com.farmerxential.agri.core.enums.TenantType
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern

data class CreateTenantRequest(
    @field:NotBlank(message = "Name is required")
    val name: String,

    @field:NotBlank(message = "Slug is required")
    @field:Pattern(regexp = "^[a-z0-9-]+$", message = "Slug must contain only lowercase letters, numbers, and hyphens")
    val slug: String,

    val type: TenantType = TenantType.COMPANY
)
