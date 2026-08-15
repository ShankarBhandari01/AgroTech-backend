package com.farmerxential.agri.modules.users.extensionagents.data.repository

import com.farmerxential.agri.modules.users.extensionagents.data.entity.ExtensionWorkerProfileEntity
import kotlinx.coroutines.flow.Flow
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface ExtensionWorkerR2dbcRepository : CoroutineCrudRepository<ExtensionWorkerProfileEntity, UUID> {
    suspend fun findByUserId(userId: UUID): ExtensionWorkerProfileEntity?
    fun findAllByRegionId(regionId: UUID): Flow<ExtensionWorkerProfileEntity>
    fun findAllByTenantId(tenantId: UUID): Flow<ExtensionWorkerProfileEntity>
}
