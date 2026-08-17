package com.farmerxential.agri.modules.auth.dto.response

import java.util.UUID

data class PermissionSummary(val id: UUID, val name: String, val description: String?)
