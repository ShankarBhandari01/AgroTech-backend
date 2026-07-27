package com.farmerxential.agri.modules.farmers.domain.usecase

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.enums.RoleEnum
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.core.utils.paginationOffset
import com.farmerxential.agri.modules.auth.dto.request.RegisterUserRequest
import com.farmerxential.agri.modules.auth.usecases.RegisterUserUseCase
import com.farmerxential.agri.modules.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.farmers.domain.port.FarmerRepositoryPort
import com.farmerxential.agri.modules.farmers.dto.request.CreateFarmerRequest
import com.farmerxential.agri.modules.farmers.dto.request.UpdateFarmerProfileRequest
import com.farmerxential.agri.modules.farmers.dto.request.UpdateFarmerStatusRequest
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime
import java.util.UUID

interface FarmerService {
    suspend fun getRankedFarmers(tenantIdStr: String, page: Int = 1, limit: Int = 10): Flow<Farmer>
    suspend fun getRankedFarmersPaginated(tenantIdStr: String, page: Int = 1, limit: Int = 10): PagedResponse<Farmer>
    suspend fun getFarmerByUserId(userId: UUID): Farmer
    suspend fun createFarmer(tenantIdHeader: String, request: CreateFarmerRequest): Farmer
    suspend fun createFarmers(tenantIdHeader: String, requests: List<CreateFarmerRequest>): List<Farmer>
    suspend fun updateFarmerProfile(userId: UUID, request: UpdateFarmerProfileRequest): Farmer
    suspend fun deleteFarmer(userId: UUID)
    suspend fun updateVerificationStatus(farmerId: UUID, request: UpdateFarmerStatusRequest): Farmer
}

@Service
class FarmerServiceImpl(
    private val farmerRepository: FarmerRepositoryPort,
    private val tenantResolver: TenantResolver,
    private val registerUserUseCase: RegisterUserUseCase
) : FarmerService {

    override suspend fun getRankedFarmers(tenantIdStr: String, page: Int, limit: Int): Flow<Farmer> {
        val tenantUuid = tenantResolver.resolve(tenantIdStr) ?: return emptyFlow()
        val offset = paginationOffset(page, limit)
        return farmerRepository.findRankedFarmersByTenant(tenantUuid, limit, offset)
    }

    override suspend fun getRankedFarmersPaginated(tenantIdStr: String, page: Int, limit: Int): PagedResponse<Farmer> {
        val tenantUuid = tenantResolver.resolve(tenantIdStr)
            ?: return PagedResponse(emptyList(), page, limit, 0)
        val offset = paginationOffset(page, limit)
        val data = farmerRepository.findRankedFarmersByTenant(tenantUuid, limit, offset).toList()
        val total = farmerRepository.countByTenantId(tenantUuid)
        return PagedResponse(data, page, limit, total)
    }

    override suspend fun getFarmerByUserId(userId: UUID): Farmer {
        return farmerRepository.findByUserId(userId)
            ?: throw IllegalArgumentException("Farmer profile not found for user ID: $userId")
    }

    @Transactional
    override suspend fun createFarmer(tenantIdHeader: String, request: CreateFarmerRequest): Farmer {
        val user = registerUserUseCase.execute(
            RegisterUserRequest(
                firstName = request.firstName,
                lastName = request.lastName,
                email = request.email,
                phone = request.phone,
                address = request.address,
                password = request.password,
                roles = listOf(RoleEnum.FARMER.name),
                userProfile = request.profile
            ),
            tenantIdHeader
        )

        return farmerRepository.findByUserId(user.id!!)
            ?: throw IllegalStateException("Farmer profile was not created for user ${user.id}")
    }

    // Mirrors Nest's FarmerService.createFarmersList — Promise.all(dtos.map(createFarmer)) for
    // genuine parallel creation via the exact same per-farmer path as the single-create endpoint.
    // Nest also 400s up front if any element's userProfile is null; Kotlin's CreateFarmerRequest
    // already defaults `profile` to an empty CreateFarmerProfileRequest() rather than allowing
    // null, so that specific check is structurally moot here — nothing to replicate.
    override suspend fun createFarmers(tenantIdHeader: String, requests: List<CreateFarmerRequest>): List<Farmer> {
        return coroutineScope {
            requests.map { async { createFarmer(tenantIdHeader, it) } }.awaitAll()
        }
    }

    override suspend fun updateFarmerProfile(userId: UUID, request: UpdateFarmerProfileRequest): Farmer {
        val existing = farmerRepository.findByUserId(userId)
            ?: throw IllegalArgumentException("Farmer profile not found for user ID: $userId")

        val updated = existing.copy(
            location = request.location ?: existing.location,
            farmSize = request.farmSize ?: existing.farmSize,
            state = request.state ?: existing.state,
            lga = request.lga ?: existing.lga,
            profilePicture = request.profilePicture ?: existing.profilePicture,
            nin = request.nin ?: existing.nin,
            gender = request.gender ?: existing.gender,
            householdSize = request.householdSize ?: existing.householdSize,
            dependents = request.dependents ?: existing.dependents,
            educationLevel = request.educationLevel ?: existing.educationLevel,
            landTenure = request.landTenure ?: existing.landTenure,
            farmPhoto = request.farmPhoto ?: existing.farmPhoto,
            incomeBand = request.incomeBand ?: existing.incomeBand,
            supportReceived = request.supportReceived ?: existing.supportReceived,
            marketAccess = request.marketAccess ?: existing.marketAccess,
            distanceToMarket = request.distanceToMarket ?: existing.distanceToMarket,
            updatedAt = LocalDateTime.now()
        )

        return farmerRepository.update(updated)
    }

    override suspend fun deleteFarmer(userId: UUID) {
        farmerRepository.findByUserId(userId)
            ?: throw IllegalArgumentException("Farmer profile not found for user ID: $userId")
        farmerRepository.deleteByUserId(userId)
    }

    override suspend fun updateVerificationStatus(
        farmerId: UUID,
        request: UpdateFarmerStatusRequest
    ): Farmer {
        val profile = farmerRepository.findById(farmerId)
            ?: throw IllegalArgumentException("Farmer profile not found with ID: $farmerId")

        val updated = profile.copy(
            verificationStatus = request.status.uppercase(),
            rejectionReason = if (request.status.equals("REJECTED", ignoreCase = true)) request.reason else null
        )

        return farmerRepository.update(updated)
    }
}
