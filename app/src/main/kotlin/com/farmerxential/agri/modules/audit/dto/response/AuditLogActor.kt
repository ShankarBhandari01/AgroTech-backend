package com.farmerxential.agri.modules.audit.dto.response

import java.util.UUID

data class AuditLogActor(
    val id: UUID,
    val firstName: String,
    val lastName: String,
    val email: String?
)
