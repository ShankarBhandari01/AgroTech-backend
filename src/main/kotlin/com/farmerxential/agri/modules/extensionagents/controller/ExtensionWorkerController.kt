package com.farmerxential.agri.modules.extensionagents.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.extensionagents.domain.model.ExtensionWorker
import com.farmerxential.agri.modules.extensionagents.dto.request.CreateExtensionWorkerRequest
import com.farmerxential.agri.modules.extensionagents.domain.usecase.ExtensionWorkerService
import com.farmerxential.agri.modules.extensionagents.dto.request.UpdateExtensionWorkerRequest
import jakarta.validation.Valid
import kotlinx.coroutines.flow.Flow
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.util.UUID

/** Mounted at /agents to match Nest's real routes (/agents, /agents/create-agent, ...). */
@RestController
@RequestMapping("/agents")
class ExtensionWorkerController(
    private val service: ExtensionWorkerService
) {

    @GetMapping
    suspend fun getAllWorkers(): Flow<ExtensionWorker> {
        return service.getAllWorkers()
    }

    // NOTE: faithfully mirrors Nest's @Roles(ADMIN) + @Permissions(Permission.AGENT_CREATE) on
    // this exact route. "agent:create" is never seeded into the permissions table by Nest's own
    // seed script (it only seeds PermissionEnum's values; AGENT_CREATE comes from a separate,
    // parallel `Permission` const object) and no role is ever granted it — so in Nest itself this
    // check always denies every ADMIN caller. That's ported as-is rather than "fixed", since the
    // instruction was to mirror real Nest behavior, not repair it.
    @PostMapping("/create-agent")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN') and @permissionChecker.hasAny(authentication, 'agent:create')")
    suspend fun createAgent(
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

    @GetMapping("/{userId}")
    suspend fun getWorkerByUserId(@PathVariable userId: UUID): ApiResponse<ExtensionWorker> {
        val worker = service.getWorkerByUserId(userId)
        return ApiResponse(
            success = true,
            message = "Extension worker profile retrieved",
            data = worker
        )
    }

    @PutMapping("/{userId}")
    suspend fun updateWorker(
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

    @DeleteMapping("/{userId}")
    suspend fun deleteWorker(@PathVariable userId: UUID): ApiResponse<Boolean> {
        service.deleteWorker(userId)
        return ApiResponse(
            success = true,
            message = "Extension worker profile deleted",
            data = true
        )
    }
}
