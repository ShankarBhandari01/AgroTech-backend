package com.farmerxential.agri.modules.users.extensionagents.data.repository

import com.farmerxential.agri.modules.users.extensionagents.data.entity.ExtensionWorkerProfileEntity
import com.farmerxential.agri.modules.users.extensionagents.domain.model.ExtensionWorker
import com.farmerxential.agri.modules.users.extensionagents.domain.port.ExtensionWorkerRepositoryPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class ExtensionWorkerRepositoryAdapter(
    private val repository: ExtensionWorkerR2dbcRepository,
    private val specialtyRepository: ExtensionWorkerSpecialtyR2dbcRepository
) : ExtensionWorkerRepositoryPort {

    override fun findAll(): Flow<ExtensionWorker> = repository.findAll().map { it.toDomain() }

    override suspend fun findByUserId(userId: UUID): ExtensionWorker? = repository.findByUserId(userId)?.toDomain()

    override fun findAllByRegionId(regionId: UUID): Flow<ExtensionWorker> =
        repository.findAllByRegionId(regionId).map { it.toDomain() }

    override fun findAllByTenantId(tenantId: UUID): Flow<ExtensionWorker> =
        repository.findAllByTenantId(tenantId).map { it.toDomain() }

    override suspend fun create(worker: ExtensionWorker): ExtensionWorker = repository.save(worker.toEntity()).toDomain()

    override suspend fun update(worker: ExtensionWorker): ExtensionWorker = repository.save(worker.toEntity()).toDomain()

    override suspend fun deleteByUserId(userId: UUID) {
        val existing = repository.findByUserId(userId) ?: return
        repository.delete(existing)
    }

    override fun findSpecialtyIdsForWorker(workerId: UUID): Flow<UUID> =
        specialtyRepository.findAllByWorkerId(workerId).map { it.specialtyId }

    override suspend fun assignSpecialty(workerId: UUID, specialtyId: UUID) =
        specialtyRepository.assignSpecialty(workerId, specialtyId)

    override suspend fun replaceSpecialties(workerId: UUID, specialtyIds: List<UUID>) {
        specialtyRepository.deleteAllByWorkerId(workerId)
        specialtyIds.forEach { specialtyRepository.assignSpecialty(workerId, it) }
    }

    private fun ExtensionWorkerProfileEntity.toDomain() = ExtensionWorker(
        id = id, userId = userId, tenantId = tenantId, regionId = regionId,
        activeCases = activeCases, createdAt = createdAt, updatedAt = updatedAt
    )

    private fun ExtensionWorker.toEntity() = ExtensionWorkerProfileEntity(
        id = id, userId = userId, tenantId = tenantId, regionId = regionId,
        activeCases = activeCases, createdAt = createdAt, updatedAt = updatedAt
    )
}
