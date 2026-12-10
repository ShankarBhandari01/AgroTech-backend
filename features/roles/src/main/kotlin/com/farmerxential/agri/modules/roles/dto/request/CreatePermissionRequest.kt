package com.farmerxential.agri.modules.roles.dto.request

import jakarta.validation.constraints.NotBlank

data class CreatePermissionRequest(@field:NotBlank(message = "Name is required") val name: String, val description: String? = null)
