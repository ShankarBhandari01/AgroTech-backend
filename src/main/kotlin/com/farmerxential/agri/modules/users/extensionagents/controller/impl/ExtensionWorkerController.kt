package com.farmerxential.agri.modules.users.extensionagents.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.users.extensionagents.controller.ExtensionWorkerApi
import com.farmerxential.agri.modules.users.extensionagents.domain.model.ExtensionWorker
import com.farmerxential.agri.modules.users.extensionagents.domain.usecase.ExtensionWorkerService
import com.farmerxential.agri.modules.users.extensionagents.dto.request.CreateExtensionWorkerRequest
import com.farmerxential.agri.modules.users.extensionagents.dto.request.UpdateExtensionWorkerRequest
import jakarta.validation.Valid
import kotlinx.coroutines.flow.Flow
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
class ExtensionWorkerController(
    private val service: ExtensionWorkerService
) : ExtensionWorkerApi {

    override suspend fun getAllWorkers(): Flow<ExtensionWorker> {
        return service.getAllWorkers()
    }

    override suspend fun createAgent(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: CreateExtensionWorkerRequest
    ): ApiResponse<ExtensionWorker> {
        val created = service.createAgent(tenantId, request)
        return ApiResponse(
            success = true,
            message = "Agent created!",
            data = created
        )
    }

    override suspend fun getWorkerByUserId(@PathVariable userId: UUID): ApiResponse<ExtensionWorker> {
        val worker = service.getWorkerByUserId(userId)
        return ApiResponse(
            success = true,
            message = "Extension worker profile retrieved",
            data = worker
        )
    }

    override suspend fun updateWorker(
        @PathVariable userId: UUID,
        @Valid @RequestBody request: UpdateExtensionWorkerRequest
    ): ApiResponse<ExtensionWorker> {
        val updated = service.updateWorker(userId, request)
        return ApiResponse(
            success = true,
            message = "Extension worker profile updated",
            data = updated
        )
    }

    override suspend fun deleteWorker(@PathVariable userId: UUID): ApiResponse<Boolean> {
        service.deleteWorker(userId)
        return ApiResponse(
            success = true,
            message = "Extension worker profile deleted",
            data = true
        )
    }
}
