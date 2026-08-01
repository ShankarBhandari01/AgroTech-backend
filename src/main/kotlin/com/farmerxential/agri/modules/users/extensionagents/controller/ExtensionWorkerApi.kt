package com.farmerxential.agri.modules.users.extensionagents.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.users.extensionagents.domain.model.ExtensionWorker
import com.farmerxential.agri.modules.users.extensionagents.dto.request.CreateExtensionWorkerRequest
import com.farmerxential.agri.modules.users.extensionagents.dto.request.UpdateExtensionWorkerRequest
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import kotlinx.coroutines.flow.Flow
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.util.UUID

@Tag(name = "Extension Agents", description = "Extension worker profile management and field agent operations")
@RequestMapping("/agents")
interface ExtensionWorkerApi {

    @Operation(summary = "Get list of all extension workers")
    @GetMapping
    suspend fun getAllWorkers(): Flow<ExtensionWorker>

    @Operation(summary = "Register a new extension worker agent")
    @PostMapping("/create-agent")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN') and @permissionChecker.hasAny(authentication, 'agent:create')")
    suspend fun createAgent(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: CreateExtensionWorkerRequest
    ): ApiResponse<ExtensionWorker>

    @Operation(summary = "Get extension worker profile by user ID")
    @GetMapping("/{userId}")
    suspend fun getWorkerByUserId(@PathVariable userId: UUID): ApiResponse<ExtensionWorker>

    @Operation(summary = "Update extension worker profile")
    @PutMapping("/{userId}")
    suspend fun updateWorker(
        @PathVariable userId: UUID,
        @Valid @RequestBody request: UpdateExtensionWorkerRequest
    ): ApiResponse<ExtensionWorker>

    @Operation(summary = "Delete extension worker profile")
    @DeleteMapping("/{userId}")
    suspend fun deleteWorker(@PathVariable userId: UUID): ApiResponse<Boolean>
}
