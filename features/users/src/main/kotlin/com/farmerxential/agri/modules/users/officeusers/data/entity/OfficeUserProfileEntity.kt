package com.farmerxential.agri.modules.users.officeusers.data.entity

import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

@Table("office_user_profiles")
data class OfficeUserProfileEntity(
    @Id
    val id: UUID? = null,

    @Column("user_id")
    val userId: UUID,

    @Column("tenant_id")
    val tenantId: UUID,

    @Column("employee_code")
    val employeeCode: String? = null,

    @Column("job_title")
    val jobTitle: String? = null,

    @Column("department")
    val department: String? = null,

    @Column("designation")
    val designation: String? = null,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now(),

    @Column("updated_at")
    val updatedAt: LocalDateTime = LocalDateTime.now()
)
