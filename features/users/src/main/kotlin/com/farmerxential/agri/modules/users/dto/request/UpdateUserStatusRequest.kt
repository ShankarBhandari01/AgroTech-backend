package com.farmerxential.agri.modules.users.dto.request

import jakarta.validation.constraints.NotBlank

data class UpdateUserStatusRequest(@field:NotBlank(message = "Status is required") val status: String)
