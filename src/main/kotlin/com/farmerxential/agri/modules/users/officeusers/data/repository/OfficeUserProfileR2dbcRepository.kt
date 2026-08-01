package com.farmerxential.agri.modules.users.officeusers.data.repository

import com.farmerxential.agri.modules.users.officeusers.data.entity.OfficeUserProfileEntity
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface OfficeUserProfileR2dbcRepository : CoroutineCrudRepository<OfficeUserProfileEntity, UUID> {
    suspend fun findByUserId(userId: UUID): OfficeUserProfileEntity?
}
