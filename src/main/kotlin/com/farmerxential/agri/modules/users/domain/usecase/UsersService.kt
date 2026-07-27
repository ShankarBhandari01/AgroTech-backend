package com.farmerxential.agri.modules.users.domain.usecase

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.enums.FarmerVerificationStatus
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.core.utils.paginationOffset
import com.farmerxential.agri.modules.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.dto.request.RegisterUserRequest
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.auth.usecases.RegisterUserUseCase
import com.farmerxential.agri.modules.farmers.domain.port.FarmerRepositoryPort
import com.farmerxential.agri.modules.tenant.domain.port.TenantSettingsRepositoryPort
import com.farmerxential.agri.modules.users.dto.request.UpdateUserRequest
import com.farmerxential.agri.modules.users.dto.request.UpdateUserStatusRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Service
import java.util.UUID

interface UsersService {
    suspend fun getUsersForTenant(tenantIdStr: String): Flow<User>
    suspend fun getAllUsersPaginated(tenantIdStr: String, status: String?, page: Int = 1, limit: Int = 10, search: String?): PagedResponse<User>
    suspend fun getUserById(tenantIdStr: String, userId: UUID): User
    suspend fun createUser(tenantIdHeader: String, request: RegisterUserRequest<*>): User
    suspend fun updateUser(tenantIdStr: String, userId: UUID, request: UpdateUserRequest): User
    suspend fun updateUserStatus(tenantIdStr: String, userId: UUID, request: UpdateUserStatusRequest): User
    suspend fun deleteUser(tenantIdStr: String, userId: UUID)
    suspend fun getRankedFarmersAdmin(
        tenantIdStr: String,
        lga: String?,
        status: String?,
        page: Int = 1,
        limit: Int = 10,
        isHighRisk: Boolean = false
    ): PagedResponse<Farmer>
}

/**
 * Mirrors Nest's UsersService — bundles both admin user-management and the admin-side
 * ranked-farmers/review views, since that's how NestJS's UsersController/UsersService groups
 * them (both live under /admin-dashboard). Farmer profile creation itself still goes through
 * RegisterUserUseCase; farmer verification review delegates to FarmerService, which already
 * owns that logic.
 */
@Service
class UsersServiceImpl(
    private val userRepository: UserRepositoryPort,
    private val farmerRepository: FarmerRepositoryPort,
    private val tenantSettingsRepository: TenantSettingsRepositoryPort,
    private val tenantResolver: TenantResolver,
    private val registerUserUseCase: RegisterUserUseCase
) : UsersService {
    override suspend fun getUsersForTenant(tenantIdStr: String): Flow<User> {
        val tenantUuid = tenantResolver.resolve(tenantIdStr) ?: return emptyFlow()
        return userRepository.findAllByTenantId(tenantUuid)
    }

    override suspend fun getAllUsersPaginated(
        tenantIdStr: String,
        status: String?,
        page: Int,
        limit: Int,
        search: String?
    ): PagedResponse<User> {
        val tenantUuid = tenantResolver.resolve(tenantIdStr)
            ?: return PagedResponse(emptyList(), page, limit, 0)
        val offset = paginationOffset(page, limit)
        val data = userRepository.findAllByTenantFiltered(tenantUuid, status, search, limit, offset).toList()
        val total = userRepository.countAllByTenantFiltered(tenantUuid, status, search)
        return PagedResponse(data, page, limit, total)
    }

    // Tenant-scoped on purpose — without this check, any authenticated caller could read/update/
    // delete another tenant's user just by guessing its UUID (the previous version of this
    // service didn't check, which is a real cross-tenant data leak).
    override suspend fun getUserById(tenantIdStr: String, userId: UUID): User {
        val tenantUuid = tenantResolver.resolve(tenantIdStr)
        val user = userRepository.findById(userId)
            ?: throw IllegalArgumentException("User not found with ID $userId")
        if (tenantUuid != null && user.tenantId != tenantUuid) {
            throw IllegalArgumentException("User not found with ID $userId")
        }
        return user
    }

    override suspend fun createUser(tenantIdHeader: String, request: RegisterUserRequest<*>): User {
        return registerUserUseCase.execute(request, tenantIdHeader)
    }

    override suspend fun updateUser(tenantIdStr: String, userId: UUID, request: UpdateUserRequest): User {
        val user = getUserById(tenantIdStr, userId)
        val updated = user.copy(
            firstName = request.firstName ?: user.firstName,
            lastName = request.lastName ?: user.lastName,
            phone = request.phone ?: user.phone,
            address = request.address ?: user.address
        )
        return userRepository.save(updated)
    }

    override suspend fun updateUserStatus(tenantIdStr: String, userId: UUID, request: UpdateUserStatusRequest): User {
        val user = getUserById(tenantIdStr, userId)
        return userRepository.save(user.copy(status = request.status))
    }

    override suspend fun deleteUser(tenantIdStr: String, userId: UUID) {
        val user = getUserById(tenantIdStr, userId)
        userRepository.delete(user)
    }

    // Filters mirror Nest's UserRepository.getRankedFarmers. The createdBy-based field-agent
    // visibility scoping Nest also applies there isn't ported yet — it needs the caller's own
    // role/id threaded through, out of scope for this pass.
    override suspend fun getRankedFarmersAdmin(
        tenantIdStr: String,
        lga: String?,
        status: String?,
        page: Int,
        limit: Int,
        isHighRisk: Boolean
    ): PagedResponse<Farmer> {
        val tenantUuid = tenantResolver.resolve(tenantIdStr)
            ?: return PagedResponse(emptyList(), page, limit, 0)

        val minRiskScore: Double? = if (status == "HIGH_RISK" || isHighRisk) {
            (tenantSettingsRepository.findByTenantId(tenantUuid)?.highRiskThreshold ?: 70).toDouble()
        } else {
            null
        }

        val verificationStatus: String? = when {
            status == "APPROVED" || (isHighRisk && status == null) || status == "HIGH_RISK" ->
                FarmerVerificationStatus.APPROVED.name
            status == "PENDING" -> FarmerVerificationStatus.PENDING.name
            status == "REJECTED" -> FarmerVerificationStatus.REJECTED.name
            else -> null
        }

        val offset = paginationOffset(page, limit)
        val data = farmerRepository.findFilteredRankedFarmers(
            tenantUuid, lga, verificationStatus, minRiskScore, limit, offset
        ).toList()
        val total = farmerRepository.countFilteredRankedFarmers(tenantUuid, lga, verificationStatus, minRiskScore)
        return PagedResponse(data, page, limit, total)
    }
}
