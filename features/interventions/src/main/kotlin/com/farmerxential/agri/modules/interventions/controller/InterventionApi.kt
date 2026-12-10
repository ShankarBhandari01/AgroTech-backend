package com.farmerxential.agri.modules.interventions.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.interventions.dto.request.AssignInterventionRequest
import com.farmerxential.agri.modules.interventions.dto.request.CreateInterventionRequest
import com.farmerxential.agri.modules.interventions.dto.request.UpdateInterventionRequest
import com.farmerxential.agri.modules.interventions.dto.request.UpdateInterventionStatusRequest
import com.farmerxential.agri.modules.interventions.dto.response.InterventionResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.time.LocalDate
import java.util.UUID

@Tag(name = "Interventions", description = "Field intervention log: scheduling, assignment and status")
@RequestMapping("/interventions")
interface InterventionApi {

    @Operation(summary = "List interventions, filtered and paged")
    @PreAuthorize(Authz.INTERVENTIONS_READ)
    @GetMapping
    suspend fun list(
        @CurrentTenant tenantId: String,
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false) type: String?,
        @RequestParam(required = false) workerId: UUID?,
        @RequestParam(required = false) regionId: UUID?,
        /** Inclusive, ISO `yyyy-MM-dd`, against the scheduled date. */
        @RequestParam(required = false) from: LocalDate?,
        @RequestParam(required = false) to: LocalDate?,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "20") limit: Int
    ): ApiResponse<PagedResponse<InterventionResponse>>

    @Operation(summary = "Get one intervention")
    @PreAuthorize(Authz.INTERVENTIONS_READ)
    @GetMapping("/{id}")
    suspend fun get(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID
    ): ApiResponse<InterventionResponse>

    @Operation(summary = "Log a new intervention")
    @PreAuthorize(Authz.INTERVENTIONS_MANAGE)
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun create(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: CreateInterventionRequest
    ): ApiResponse<InterventionResponse>

    @Operation(summary = "Edit an intervention's details (not its status)")
    @PreAuthorize(Authz.INTERVENTIONS_MANAGE)
    @PatchMapping("/{id}")
    suspend fun update(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateInterventionRequest
    ): ApiResponse<InterventionResponse>

    @Operation(
        summary = "Move an intervention to a new status",
        description = "pending -> in_progress -> completed; cancelled from either non-terminal " +
            "status. completed and cancelled are terminal — anything else returns 409."
    )
    @PreAuthorize(Authz.INTERVENTIONS_MANAGE)
    @PatchMapping("/{id}/status")
    suspend fun changeStatus(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateInterventionStatusRequest
    ): ApiResponse<InterventionResponse>

    @Operation(summary = "Assign an intervention to an extension worker, or unassign it")
    @PreAuthorize(Authz.INTERVENTIONS_MANAGE)
    @PatchMapping("/{id}/assign")
    suspend fun assign(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID,
        @RequestBody request: AssignInterventionRequest
    ): ApiResponse<InterventionResponse>
}
//TODO need mamagement system in frontend for this apis contracts