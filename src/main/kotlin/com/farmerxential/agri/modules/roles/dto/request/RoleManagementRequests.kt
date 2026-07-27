package com.farmerxential.agri.modules.roles.dto.request

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import java.util.UUID

data class CreateRoleRequest(@field:NotBlank(message = "Name is required") val name: String, val description: String? = null)
data class AssignPermissionsRequest(@field:NotEmpty(message = "At least one permission id is required") val permissionIds: List<UUID>)
data class CreatePermissionRequest(@field:NotBlank(message = "Name is required") val name: String, val description: String? = null)
data class CreateModuleRequest(@field:NotBlank(message = "Name is required") val name: String, val description: String? = null)
