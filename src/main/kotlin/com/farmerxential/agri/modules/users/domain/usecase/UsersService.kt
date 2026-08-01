package com.farmerxential.agri.modules.users.domain.usecase

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.enums.FarmerVerificationStatus
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.core.utils.paginationOffset
import com.farmerxential.agri.modules.users.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.users.farmers.dto.response.RankedFarmerResponse
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.dto.request.RegisterUserRequest
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.auth.usecases.RegisterUserUseCase
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerRepositoryPort
import com.farmerxential.agri.modules.users.farms.domain.usecase.FarmService
import com.farmerxential.agri.modules.roles.domain.port.RoleRepositoryPort
import com.farmerxential.agri.modules.tenant.domain.port.TenantSettingsRepositoryPort
import com.farmerxential.agri.modules.users.dto.request.UpdateUserRequest
import com.farmerxential.agri.modules.users.dto.response.AdminUserResponse
import com.farmerxential.agri.modules.users.dto.request.UpdateUserStatusRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Service
import java.util.UUID

interface UsersService {
    suspend fun getUsersForTenant(tenantIdStr: String): Flow<User>
    suspend fun getAllUsersPaginated(tenantIdStr: String, status: String?, page: Int = 1, limit: Int = 10, search: String?): PagedResponse<AdminUserResponse>
    suspend fun getUserById(tenantIdStr: String, userId: UUID): User
    suspend fun createUser(tenantIdHeader: String, request: RegisterUserRequest<*>): User
    suspend fun updateUser(tenantIdStr: String, userId: UUID, request: UpdateUserRequest, authentication: org.springframework.security.core.Authentication? = null): User
    suspend fun updateUserStatus(tenantIdStr: String, userId: UUID, request: UpdateUserStatusRequest): User
    suspend fun deleteUser(tenantIdStr: String, userId: UUID)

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
    private val roleRepository: RoleRepositoryPort,
    private val tenantSettingsRepository: TenantSettingsRepositoryPort,
    private val tenantResolver: TenantResolver,
    private val registerUserUseCase: RegisterUserUseCase,
    private val farmService: FarmService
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
    ): PagedResponse<AdminUserResponse> {
        val tenantUuid = tenantResolver.resolve(tenantIdStr)
            ?: return PagedResponse(emptyList(), page, limit, 0)
        val offset = paginationOffset(page, limit)
        val data = userRepository.findAllByTenantFiltered(tenantUuid, status, search, limit, offset).toList()
        val total = userRepository.countAllByTenantFiltered(tenantUuid, status, search)

        // Enrich each row with its role names in ONE batched query (userId -> [roleName]) rather
        // than a per-user lookup — so the directory's Roles column isn't empty.
        val userIds = data.mapNotNull { it.id }
        val rolesByUser: Map<UUID, List<String>> = if (userIds.isNotEmpty()) {
            roleRepository.findRoleNamesByUserIds(userIds).toList()
                .groupBy({ it.first }, { it.second })
        } else {
            emptyMap()
        }
        val enriched = data.map { user -> AdminUserResponse.from(user, rolesByUser[user.id] ?: emptyList()) }
        return PagedResponse(enriched, page, limit, total)
    }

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

    override suspend fun updateUser(tenantIdStr: String, userId: UUID, request: UpdateUserRequest, authentication: org.springframework.security.core.Authentication?): User {
        val user = getUserById(tenantIdStr, userId)
        
        val authorities = authentication?.authorities?.map { it.authority } ?: emptyList()
        val isExtensionWorker = authorities.contains("ROLE_EXTENSION_WORKER")
        val isAdmin = authorities.any { it == "ROLE_ADMIN" || it == "ROLE_SUPER_ADMIN" || it == "ROLE_OWNER" }
        
        if (isExtensionWorker && !isAdmin) {
            val currentUserId = authentication?.name
            if (user.createdBy?.toString() != currentUserId) {
                throw org.springframework.security.access.AccessDeniedException("Extension workers can only edit farmers they created.")
            }
        }

        val updated = user.copy(
            firstName = request.firstName ?: user.firstName,
            lastName = request.lastName ?: user.lastName,
            phone = request.phone ?: user.phone,
            address = request.address ?: user.address,
            updatedAt = java.time.LocalDateTime.now()
        )
        val saved = userRepository.save(updated)
        
        request.userProfile?.let { profileReq ->
            val existingProfile = farmerRepository.findByUserId(userId)
            if (existingProfile != null) {
                if (isExtensionWorker && !isAdmin && existingProfile.verificationStatus == FarmerVerificationStatus.APPROVED.name) {
                    throw org.springframework.security.access.AccessDeniedException("Extension workers cannot edit approved farmers.")
                }

                // Enforce business logic: if extension worker updates a rejected profile, force it to PENDING.
                // (Admins bypass this via their roles).
                val resolvedStatus = if (isExtensionWorker && !isAdmin) {
                    when (existingProfile.verificationStatus) {
                        FarmerVerificationStatus.REJECTED.name -> FarmerVerificationStatus.PENDING.name
                        else -> existingProfile.verificationStatus
                    }
                } else {
                    profileReq.verificationStatus ?: existingProfile.verificationStatus
                }

                val updatedProfile = existingProfile.copy(
                    profilePicture = profileReq.profilePicture ?: existingProfile.profilePicture,
                    nin = profileReq.nin ?: existingProfile.nin,
                    gender = profileReq.gender ?: existingProfile.gender,
                    dateOfBirth = profileReq.dateOfBirth?.let { java.time.LocalDate.parse(it).atStartOfDay() } ?: existingProfile.dateOfBirth,
                    householdSize = profileReq.householdSize ?: existingProfile.householdSize,
                    dependents = profileReq.dependents ?: existingProfile.dependents,
                    educationLevel = profileReq.educationLevel ?: existingProfile.educationLevel,
                    incomeBand = profileReq.incomeBand ?: existingProfile.incomeBand,
                    supportReceived = profileReq.supportReceived ?: existingProfile.supportReceived,
                    marketAccess = profileReq.marketAccess ?: existingProfile.marketAccess,
                    distanceToMarket = profileReq.distanceToMarket ?: existingProfile.distanceToMarket,
                    verificationStatus = resolvedStatus,
                    updatedAt = java.time.LocalDateTime.now()
                )
                farmerRepository.update(updatedProfile)

                // Upsert land plots from the nested farms array (each element updates by id or inserts).
                profileReq.farms?.let { farms ->
                    farmService.saveFarmsForFarmer(userId, existingProfile.tenantId, farms)
                }
            }
        }
        
        return saved
    }

    override suspend fun updateUserStatus(tenantIdStr: String, userId: UUID, request: UpdateUserStatusRequest): User {
        val user = getUserById(tenantIdStr, userId)
        return userRepository.save(user.copy(status = request.status))
    }

    override suspend fun deleteUser(tenantIdStr: String, userId: UUID) {
        val user = getUserById(tenantIdStr, userId)
        userRepository.delete(user)
    }


}
