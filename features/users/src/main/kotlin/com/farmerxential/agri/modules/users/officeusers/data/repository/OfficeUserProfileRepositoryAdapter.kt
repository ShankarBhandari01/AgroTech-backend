package com.farmerxential.agri.modules.users.officeusers.data.repository

import com.farmerxential.agri.modules.users.officeusers.data.entity.OfficeUserProfileEntity
import com.farmerxential.agri.modules.users.officeusers.domain.model.OfficeUserProfile
import com.farmerxential.agri.modules.users.officeusers.domain.port.OfficeUserProfileRepositoryPort
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class OfficeUserProfileRepositoryAdapter(
    private val repository: OfficeUserProfileR2dbcRepository
) : OfficeUserProfileRepositoryPort {

    override suspend fun findByUserId(userId: UUID): OfficeUserProfile? = repository.findByUserId(userId)?.toDomain()

    override suspend fun save(profile: OfficeUserProfile): OfficeUserProfile = repository.save(profile.toEntity()).toDomain()

    private fun OfficeUserProfileEntity.toDomain() = OfficeUserProfile(
        id = id, userId = userId, tenantId = tenantId, employeeCode = employeeCode, jobTitle = jobTitle,
        department = department, designation = designation, createdAt = createdAt, updatedAt = updatedAt
    )

    private fun OfficeUserProfile.toEntity() = OfficeUserProfileEntity(
        id = id, userId = userId, tenantId = tenantId, employeeCode = employeeCode, jobTitle = jobTitle,
        department = department, designation = designation, createdAt = createdAt, updatedAt = updatedAt
    )
}
