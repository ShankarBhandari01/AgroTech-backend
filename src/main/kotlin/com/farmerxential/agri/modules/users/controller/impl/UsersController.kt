package com.farmerxential.agri.modules.users.controller.impl

import com.farmerxential.agri.core.aspect.Trace
import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.dto.request.RegisterUserRequest
import com.farmerxential.agri.modules.auth.usecases.RegisterUserUseCase
import com.farmerxential.agri.modules.users.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.users.farmers.domain.usecase.FarmerService
import com.farmerxential.agri.modules.users.farmers.dto.request.UpdateFarmerStatusRequest
import com.farmerxential.agri.modules.users.farmers.dto.response.RankedFarmerResponse
import com.farmerxential.agri.modules.users.controller.UsersApi
import com.farmerxential.agri.modules.users.domain.usecase.UsersService
import com.farmerxential.agri.modules.users.dto.request.UpdateUserRequest
import com.farmerxential.agri.modules.users.dto.request.UpdateUserStatusRequest
import com.farmerxential.agri.modules.users.dto.response.AdminUserResponse
import jakarta.validation.Valid
import org.springframework.security.core.Authentication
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
    ): ApiResponse<PagedResponse<AdminUserResponse>> {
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
        @Valid @RequestBody request: RegisterUserRequest<*>,
        authentication: Authentication
    ): ApiResponse<User> {
        @Suppress("UNCHECKED_CAST")
        val requestToUse = if (request.createdBy == null) {
            (request as RegisterUserRequest<Any>).copy(createdBy = authentication.name)
        } else {
            request
        }
        val user = registerUserUseCase.execute(requestToUse, tenantId)
        return ApiResponse(success = true, message = "User created successfully.", data = user)
    }

    override suspend fun updateUser(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateUserRequest,
        authentication: Authentication
    ): ApiResponse<User> {
        val updatedUser = usersService.updateUser(tenantId, id, request, authentication)
        return ApiResponse(success = true, message = "User updated successfully.", data = updatedUser)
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

    override suspend fun reviewFarmer(
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateFarmerStatusRequest
    ): ApiResponse<Farmer> {
        val updated = farmerService.updateVerificationStatus(id, request)
        return ApiResponse(success = true, message = "Farmer status reviewed successfully.", data = updated)
    }
}
