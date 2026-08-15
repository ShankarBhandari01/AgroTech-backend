package com.farmerxential.agri.modules.users.extensionagents.domain.usecase

import com.farmerxential.agri.core.enums.RoleEnum
import com.farmerxential.agri.modules.users.dto.request.RegisterUserRequest
import com.farmerxential.agri.modules.users.domain.usecase.RegisterUserUseCase
import com.farmerxential.agri.modules.users.extensionagents.domain.model.ExtensionWorker
import com.farmerxential.agri.modules.users.extensionagents.domain.port.ExtensionWorkerRepositoryPort
import com.farmerxential.agri.modules.users.extensionagents.dto.request.CreateExtensionWorkerRequest
import com.farmerxential.agri.modules.users.extensionagents.dto.request.UpdateExtensionWorkerRequest
import kotlinx.coroutines.flow.Flow
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

interface ExtensionWorkerService {
    fun getAllWorkers(): Flow<ExtensionWorker>
    suspend fun createAgent(tenantIdHeader: String, request: CreateExtensionWorkerRequest): ExtensionWorker
    suspend fun getWorkerByUserId(userId: UUID): ExtensionWorker
    suspend fun updateWorker(userId: UUID, request: UpdateExtensionWorkerRequest): ExtensionWorker
    suspend fun deleteWorker(userId: UUID)
}

@Service
class ExtensionWorkerServiceImpl(
    private val repository: ExtensionWorkerRepositoryPort,
    private val registerUserUseCase: RegisterUserUseCase
) : ExtensionWorkerService {
    override fun getAllWorkers(): Flow<ExtensionWorker> {
        return repository.findAll()
    }

    // Same shape as FarmerService.createFarmer: the actual user+profile creation (including the
    // EXTENSION_WORKER branch of the role switch-case) lives in RegisterUserUseCase, matching
    // Nest's ExtensionWorkerController -> ExtensionWorkerService.register() -> RegisterUserUseCase.
    @Transactional
    override suspend fun createAgent(tenantIdHeader: String, request: CreateExtensionWorkerRequest): ExtensionWorker {
        val user = registerUserUseCase.execute(
            RegisterUserRequest(
                firstName = request.firstName,
                lastName = request.lastName,
                email = request.email,
                phone = request.phone,
                address = request.address,
                password = request.password,
                roles = listOf(RoleEnum.EXTENSION_WORKER.name),
                userProfile = request.userProfile
            ),
            tenantIdHeader
        )

        return repository.findByUserId(user.id!!)
            ?: throw IllegalStateException("Extension worker profile was not created for user ${user.id}")
    }

    override suspend fun getWorkerByUserId(userId: UUID): ExtensionWorker {
        return repository.findByUserId(userId)
            ?: throw IllegalArgumentException("Extension worker profile not found for user ID $userId")
    }

    override suspend fun updateWorker(userId: UUID, request: UpdateExtensionWorkerRequest): ExtensionWorker {
        val existing = repository.findByUserId(userId)
            ?: throw IllegalArgumentException("Extension worker profile not found for user ID $userId")
        val updated = existing.copy(
            regionId = request.regionId ?: existing.regionId,
            activeCases = request.activeCases ?: existing.activeCases
        )
        return repository.update(updated)
    }

    override suspend fun deleteWorker(userId: UUID) {
        repository.findByUserId(userId)
            ?: throw IllegalArgumentException("Extension worker profile not found for user ID $userId")
        repository.deleteByUserId(userId)
    }
}
