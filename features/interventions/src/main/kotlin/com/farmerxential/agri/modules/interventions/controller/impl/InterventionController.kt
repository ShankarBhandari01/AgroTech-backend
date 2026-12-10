package com.farmerxential.agri.modules.interventions.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.interventions.controller.InterventionApi
import com.farmerxential.agri.modules.interventions.domain.model.InterventionFilters
import com.farmerxential.agri.modules.interventions.domain.model.InterventionStatus
import com.farmerxential.agri.modules.interventions.domain.usecase.InterventionService
import com.farmerxential.agri.modules.interventions.dto.request.AssignInterventionRequest
import com.farmerxential.agri.modules.interventions.dto.request.CreateInterventionRequest
import com.farmerxential.agri.modules.interventions.dto.request.UpdateInterventionRequest
import com.farmerxential.agri.modules.interventions.dto.request.UpdateInterventionStatusRequest
import com.farmerxential.agri.modules.interventions.dto.response.InterventionResponse
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import java.time.LocalDate
import java.util.UUID

@RestController
class InterventionController(
    private val service: InterventionService
) : InterventionApi {

    override suspend fun list(
        @CurrentTenant tenantId: String,
        @RequestParam(required = false) status: String?,
        @RequestParam(required = false) type: String?,
        @RequestParam(required = false) workerId: UUID?,
        @RequestParam(required = false) regionId: UUID?,
        @RequestParam(required = false) from: LocalDate?,
        @RequestParam(required = false) to: LocalDate?,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "20") limit: Int
    ): ApiResponse<PagedResponse<InterventionResponse>> {
        val result = service.list(tenantId, InterventionFilters(
            status = status?.toStatusOrThrow(),
            type = type,
            workerId = workerId,
            regionId = regionId,
            from = from,
            to = to
        ), page, limit)

        return ApiResponse(
            message = "Interventions retrieved",
            data = PagedResponse(
                data = result.data.map(InterventionResponse::from),
                page = result.page,
                limit = result.limit,
                total = result.total
            )
        )
    }

    override suspend fun get(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID
    ): ApiResponse<InterventionResponse> =
        ApiResponse(message = "Intervention retrieved", data = InterventionResponse.from(service.get(tenantId, id)))

    override suspend fun create(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: CreateInterventionRequest
    ): ApiResponse<InterventionResponse> =
        ApiResponse(message = "Intervention created", data = InterventionResponse.from(service.create(tenantId, request)))

    override suspend fun update(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateInterventionRequest
    ): ApiResponse<InterventionResponse> =
        ApiResponse(message = "Intervention updated", data = InterventionResponse.from(service.update(tenantId, id, request)))

    override suspend fun changeStatus(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateInterventionStatusRequest
    ): ApiResponse<InterventionResponse> {
        // @NotNull on the DTO catches an absent status; it also catches an unrecognised one,
        // because the enum's @JsonCreator answers null rather than throwing for a word it does
        // not know. Both arrive here as null only if validation is somehow bypassed.
        val status = request.status
            ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Status is required")
        val updated = service.changeStatus(tenantId, id, status, request.outcome)
        return ApiResponse(message = "Intervention marked ${status.wire}", data = InterventionResponse.from(updated))
    }

    override suspend fun assign(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID,
        @RequestBody request: AssignInterventionRequest
    ): ApiResponse<InterventionResponse> {
        val updated = service.assign(tenantId, id, request.extensionWorkerId)
        val message = if (request.extensionWorkerId == null) "Intervention unassigned" else "Intervention assigned"
        return ApiResponse(message = message, data = InterventionResponse.from(updated))
    }

    private fun String.toStatusOrThrow(): InterventionStatus =
        InterventionStatus.fromWire(this)
            ?: throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Unknown status '$this' — expected one of: ${InterventionStatus.entries.joinToString { it.wire }}"
            )
}
