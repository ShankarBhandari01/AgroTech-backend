package com.farmerxential.agri.modules.users.extensionagents.domain.usecase

import com.farmerxential.agri.modules.users.extensionagents.domain.model.ExtensionWorker
import com.farmerxential.agri.modules.users.extensionagents.dto.request.CreateExtensionWorkerRequest
import com.farmerxential.agri.modules.users.extensionagents.dto.request.UpdateExtensionWorkerRequest
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface ExtensionWorkerService {
    fun getAllWorkers(): Flow<ExtensionWorker>
    suspend fun createAgent(tenantIdHeader: String, request: CreateExtensionWorkerRequest): ExtensionWorker
    suspend fun getWorkerByUserId(userId: UUID): ExtensionWorker
    suspend fun updateWorker(userId: UUID, request: UpdateExtensionWorkerRequest): ExtensionWorker
    suspend fun deleteWorker(userId: UUID)
}
