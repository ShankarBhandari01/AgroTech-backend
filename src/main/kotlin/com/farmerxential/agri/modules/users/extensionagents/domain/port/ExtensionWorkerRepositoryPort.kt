package com.farmerxential.agri.modules.users.extensionagents.domain.port

import com.farmerxential.agri.modules.users.extensionagents.domain.model.ExtensionWorker
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface ExtensionWorkerRepositoryPort {
    fun findAll(): Flow<ExtensionWorker>
    suspend fun findByUserId(userId: UUID): ExtensionWorker?
    fun findAllByRegionId(regionId: UUID): Flow<ExtensionWorker>
    fun findAllByTenantId(tenantId: UUID): Flow<ExtensionWorker>
    suspend fun create(worker: ExtensionWorker): ExtensionWorker
    suspend fun update(worker: ExtensionWorker): ExtensionWorker
    suspend fun deleteByUserId(userId: UUID)
    fun findSpecialtyIdsForWorker(workerId: UUID): Flow<UUID>
    suspend fun assignSpecialty(workerId: UUID, specialtyId: UUID)
    /** Replace the worker's specialties with exactly [specialtyIds] (clears then re-assigns). */
    suspend fun replaceSpecialties(workerId: UUID, specialtyIds: List<UUID>)
}
