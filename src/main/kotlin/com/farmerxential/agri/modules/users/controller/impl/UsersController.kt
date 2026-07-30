package com.farmerxential.agri.modules.users.controller.impl

import com.farmerxential.agri.core.aspect.Trace
import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.dto.request.RegisterUserRequest
import com.farmerxential.agri.modules.auth.usecases.RegisterUserUseCase
import com.farmerxential.agri.modules.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.farmers.domain.usecase.FarmerService
import com.farmerxential.agri.modules.farmers.dto.request.UpdateFarmerStatusRequest
import com.farmerxential.agri.modules.users.controller.UsersApi
import com.farmerxential.agri.modules.users.domain.usecase.UsersService
import com.farmerxential.agri.modules.users.dto.request.UpdateUserRequest
import com.farmerxential.agri.modules.users.dto.request.UpdateUserStatusRequest
import jakarta.validation.Valid
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
class UsersController(
    private val usersService: UsersService,
    private val registerUserUseCase: RegisterUserUseCase,
    private val farmerService: FarmerService
) : UsersApi {

    override suspend fun getAllUsers(
        @CurrentTenant tenantId: String,
        @RequestParam(required = false) status: String?,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "10") limit: Int,
        @RequestParam(required = false) search: String?
    ): ApiResponse<PagedResponse<User>> {
        val result = usersService.getAllUsersPaginated(tenantId, status, page, limit, search)
        return ApiResponse(success = true, message = "Users fetched successfully.", data = result)
    }

    override suspend fun getUserById(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID
    ): ApiResponse<User> {
        val user = usersService.getUserById(tenantId, id)
        return ApiResponse(success = true, message = "User fetched successfully.", data = user)
    }

    override suspend fun createUser(
        @CurrentTenant tenantId: String,
        @Valid @RequestBody request: RegisterUserRequest<*>
    ): ApiResponse<User> {
        val user = registerUserUseCase.execute(request, tenantId)
        return ApiResponse(success = true, message = "User created successfully.", data = user)
    }

    override suspend fun updateUser(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateUserRequest
    ): ApiResponse<User> {
        val user = usersService.updateUser(tenantId, id, request)
        return ApiResponse(success = true, message = "User updated successfully.", data = user)
    }

    override suspend fun updateUserStatus(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateUserStatusRequest
    ): ApiResponse<User> {
        val user = usersService.updateUserStatus(tenantId, id, request)
        return ApiResponse(success = true, message = "User status updated to ${request.status}.", data = user)
    }

    override suspend fun deleteUser(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID
    ): ApiResponse<Nothing> {
        usersService.deleteUser(tenantId, id)
        return ApiResponse(success = true, message = "User deleted successfully.")
    }

    override suspend fun getRankedFarmers(
        @CurrentTenant tenantId: String,
        @RequestParam(required = false) lga: String?,
        @RequestParam(required = false) status: String?,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "10") limit: Int,
        @RequestParam(required = false, name = "isHighRisk") isHighRisk: Boolean?
    ): ApiResponse<PagedResponse<Farmer>> {
        val data = usersService.getRankedFarmersAdmin(tenantId, lga, status, page, limit, isHighRisk ?: false)
        return ApiResponse(success = true, message = "Ranked farmers fetched successfully.", data = data)
    }

    override suspend fun reviewFarmer(
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateFarmerStatusRequest
    ): ApiResponse<Farmer> {
        val updated = farmerService.updateVerificationStatus(id, request)
        return ApiResponse(success = true, message = "Farmer status reviewed successfully.", data = updated)
    }
}
