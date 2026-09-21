package com.farmerxential.agri.modules.roles.data.repository

import java.util.UUID

/** Read projection: which role name belongs to which user (for batch role enrichment). */
data class UserRoleNameProjection(val userId: UUID, val name: String)
