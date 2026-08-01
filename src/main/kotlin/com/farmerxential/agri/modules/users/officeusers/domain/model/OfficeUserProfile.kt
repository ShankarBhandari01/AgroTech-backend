package com.farmerxential.agri.modules.users.officeusers.domain.model

import java.time.LocalDateTime
import java.util.UUID

data class OfficeUserProfile(
    val id: UUID? = null,
    val userId: UUID,
    val tenantId: UUID,
    val employeeCode: String? = null,
    val jobTitle: String? = null,
    val department: String? = null,
    val designation: String? = null,
    val createdAt: LocalDateTime = LocalDateTime.now(),
    val updatedAt: LocalDateTime = LocalDateTime.now()
)
