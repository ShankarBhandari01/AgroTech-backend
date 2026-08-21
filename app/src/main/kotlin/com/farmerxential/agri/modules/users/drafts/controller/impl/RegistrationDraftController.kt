package com.farmerxential.agri.modules.users.drafts.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.modules.users.drafts.controller.RegistrationDraftApi
import com.farmerxential.agri.modules.users.drafts.domain.usecase.RegistrationDraftService
import com.farmerxential.agri.modules.users.drafts.dto.request.SaveRegistrationDraftRequest
import com.farmerxential.agri.modules.users.drafts.dto.response.RegistrationDraftResponse
import com.farmerxential.agri.modules.users.drafts.dto.response.RegistrationDraftSummaryResponse
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

/**
 * The owner is always [CurrentUser.userId] and the tenant always [CurrentUser.tenantId] — both from
 * the authenticated JWT, never from the path or the body. A draft id in the URL is therefore not
 * enough to reach a draft: it must also be yours.
 */
@RestController
class RegistrationDraftController(
    private val service: RegistrationDraftService
) : RegistrationDraftApi {

    override suspend fun create(
        user: CurrentUser,
        @RequestBody request: SaveRegistrationDraftRequest
    ): ApiResponse<RegistrationDraftResponse> {
        val draft = service.create(user.tenantId, user.userId, request.payload.toString(), request.currentStep)
        return ApiResponse(message = "Draft started", data = RegistrationDraftResponse.from(draft))
    }

    override suspend fun save(
        user: CurrentUser,
        @PathVariable id: UUID,
        @RequestBody request: SaveRegistrationDraftRequest
    ): ApiResponse<RegistrationDraftResponse> {
        val draft = service.save(
            tenantIdHeader = user.tenantId,
            ownerId = user.userId,
            id = id,
            payload = request.payload.toString(),
            currentStep = request.currentStep,
            expectedVersion = request.version
        )
        return ApiResponse(message = "Draft saved", data = RegistrationDraftResponse.from(draft))
    }

    override suspend fun list(user: CurrentUser): ApiResponse<List<RegistrationDraftSummaryResponse>> =
        ApiResponse(
            message = "Drafts retrieved",
            data = service.list(user.tenantId, user.userId).map(RegistrationDraftSummaryResponse::from)
        )

    override suspend fun get(user: CurrentUser, @PathVariable id: UUID): ApiResponse<RegistrationDraftResponse> =
        ApiResponse(
            message = "Draft retrieved",
            data = RegistrationDraftResponse.from(service.get(user.tenantId, user.userId, id))
        )

    override suspend fun delete(user: CurrentUser, @PathVariable id: UUID): ApiResponse<Nothing> {
        service.delete(user.tenantId, user.userId, id)
        return ApiResponse(message = "Draft discarded", data = null)
    }
}
