package com.farmerxential.agri.modules.users.extensionagents.data.repository

import com.farmerxential.agri.modules.users.extensionagents.data.entity.ExtensionWorkerProfileEntity
import com.farmerxential.agri.modules.users.extensionagents.data.entity.ExtensionWorkerSpecialtyEntity
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface ExtensionWorkerR2dbcRepository : CoroutineCrudRepository<ExtensionWorkerProfileEntity, UUID> {
    suspend fun findByUserId(userId: UUID): ExtensionWorkerProfileEntity?
    fun findAllByRegionId(regionId: UUID): Flow<ExtensionWorkerProfileEntity>
    fun findAllByTenantId(tenantId: UUID): Flow<ExtensionWorkerProfileEntity>
}

@Repository
interface ExtensionWorkerSpecialtyR2dbcRepository : CoroutineCrudRepository<ExtensionWorkerSpecialtyEntity, UUID> {
    fun findAllByWorkerId(workerId: UUID): Flow<ExtensionWorkerSpecialtyEntity>

    @Query("""
        INSERT INTO extension_worker_specialties (worker_id, specialty_id, created_at)
        VALUES (:workerId, :specialtyId, NOW())
        ON CONFLICT DO NOTHING
    """)
    suspend fun assignSpecialty(workerId: UUID, specialtyId: UUID)

    /** Clear a worker's specialties — used to bulk-replace the set on edit. */
    suspend fun deleteAllByWorkerId(workerId: UUID)
}
