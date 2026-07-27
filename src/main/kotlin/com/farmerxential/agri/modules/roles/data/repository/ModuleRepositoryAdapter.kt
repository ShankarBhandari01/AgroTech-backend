package com.farmerxential.agri.modules.roles.data.repository

import com.farmerxential.agri.modules.roles.data.entity.ModuleEntity
import com.farmerxential.agri.modules.roles.domain.model.PlatformModule
import com.farmerxential.agri.modules.roles.domain.port.ModuleRepositoryPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.springframework.stereotype.Component

@Component
class ModuleRepositoryAdapter(
    private val repository: ModuleR2dbcRepository
) : ModuleRepositoryPort {

    override fun findAll(): Flow<PlatformModule> = repository.findAll().map { it.toDomain() }

    override suspend fun save(module: PlatformModule): PlatformModule = repository.save(module.toEntity()).toDomain()

    private fun ModuleEntity.toDomain() = PlatformModule(
        id = id, name = name, description = description, tenantId = tenantId, createdAt = createdAt, updatedAt = updatedAt
    )

    private fun PlatformModule.toEntity() = ModuleEntity(
        id = id, name = name, description = description, tenantId = tenantId, createdAt = createdAt, updatedAt = updatedAt
    )
}
