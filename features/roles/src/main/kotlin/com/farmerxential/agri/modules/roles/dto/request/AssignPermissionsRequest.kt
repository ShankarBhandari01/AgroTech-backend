package com.farmerxential.agri.modules.roles.dto.request

import jakarta.validation.constraints.NotEmpty
import java.util.UUID

data class AssignPermissionsRequest(@field:NotEmpty(message = "At least one permission id is required") val permissionIds: List<UUID>)
