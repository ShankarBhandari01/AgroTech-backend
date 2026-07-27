package com.farmerxential.agri.modules.users.dto.request

import jakarta.validation.constraints.NotBlank

data class UpdateUserRequest(
    val firstName: String? = null,
    val lastName: String? = null,
    val phone: String? = null,
    val address: String? = null
)

data class UpdateUserStatusRequest(@field:NotBlank(message = "Status is required") val status: String)
