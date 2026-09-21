package com.farmerxential.agri.modules.roles.data.repository

import java.util.UUID

/** Read projection linking a role to one of its permissions (id + name). */
data class RolePermissionProjection(val roleId: UUID, val permissionId: UUID, val permissionName: String)
