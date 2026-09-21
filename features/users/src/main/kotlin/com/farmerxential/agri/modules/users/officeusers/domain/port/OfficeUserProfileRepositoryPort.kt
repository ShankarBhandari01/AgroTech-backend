package com.farmerxential.agri.modules.users.officeusers.domain.port

import com.farmerxential.agri.modules.users.officeusers.domain.model.OfficeUserProfile
import java.util.UUID

interface OfficeUserProfileRepositoryPort {
    suspend fun findByUserId(userId: UUID): OfficeUserProfile?
    suspend fun save(profile: OfficeUserProfile): OfficeUserProfile
}
