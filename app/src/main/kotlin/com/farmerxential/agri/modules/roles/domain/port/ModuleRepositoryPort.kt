package com.farmerxential.agri.modules.roles.domain.port

import com.farmerxential.agri.modules.roles.domain.model.PlatformModule
import kotlinx.coroutines.flow.Flow

interface ModuleRepositoryPort {
    fun findAll(): Flow<PlatformModule>
    suspend fun save(module: PlatformModule): PlatformModule
}
