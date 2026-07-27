package com.farmerxential.agri.modules.auth.usecases

import com.farmerxential.agri.core.enums.FarmerVerificationStatus
import com.farmerxential.agri.core.enums.RoleEnum
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.users.domain.model.OfficeUserProfile
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.auth.dto.request.RegisterUserRequest
import com.farmerxential.agri.modules.tenant.domain.port.TenantSettingsRepositoryPort
import com.farmerxential.agri.modules.extensionagents.domain.model.ExtensionWorker
import com.farmerxential.agri.modules.extensionagents.domain.port.ExtensionWorkerRepositoryPort
import com.farmerxential.agri.modules.extensionagents.dto.request.ExtensionWorkerProfileRequest
import com.farmerxential.agri.modules.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.farmers.domain.port.FarmerRepositoryPort
import com.farmerxential.agri.modules.farmers.dto.request.CreateFarmerProfileRequest
import com.farmerxential.agri.modules.machinelearning.domain.usecase.PredictionService
import com.farmerxential.agri.modules.roles.domain.port.RoleRepositoryPort
import com.farmerxential.agri.modules.users.domain.port.OfficeUserProfileRepositoryPort
import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * Ports Nest's RegisterUserUseCase: the single entry point that creates a user, assigns their
 * role(s), and — for roles that carry a profile table — creates that profile from the generic
 * [RegisterUserRequest.userProfile] payload, all in one transaction. AuthController's
 * POST /auth/register and FarmerService.createFarmer both delegate here rather than each
 * building their own version of this logic.
 */
@Component
class RegisterUserUseCase(
    private val userRepository: UserRepositoryPort,
    private val roleRepository: RoleRepositoryPort,
    private val tenantResolver: TenantResolver,
    private val tenantSettingsRepository: TenantSettingsRepositoryPort,
    private val farmerRepository: FarmerRepositoryPort,
    private val extensionWorkerRepository: ExtensionWorkerRepositoryPort,
    private val officeUserProfileRepository: OfficeUserProfileRepositoryPort,
    private val predictionService: PredictionService,
    private val objectMapper: ObjectMapper
) {
    private val logger = LoggerFactory.getLogger(RegisterUserUseCase::class.java)
    private val passwordEncoder = BCryptPasswordEncoder()

    @Transactional
    suspend fun execute(request: RegisterUserRequest<*>, tenantIdHeader: String): User {
        val tenantUuid = tenantResolver.resolve(tenantIdHeader)
            ?: throw IllegalArgumentException("Unknown tenant: $tenantIdHeader")

        if (userRepository.findByTenantIdAndEmail(tenantUuid, request.email) != null) {
            throw IllegalArgumentException("Email already in use")
        }
        if (userRepository.findByTenantIdAndPhone(tenantUuid, request.phone) != null) {
            throw IllegalArgumentException("Phone number is already in use")
        }

        val newUser = userRepository.save(
            User(
                tenantId = tenantUuid,
                firstName = request.firstName,
                lastName = request.lastName,
                email = request.email.lowercase(),
                phone = request.phone,
                address = request.address,
                passwordHash = passwordEncoder.encode(request.password)
            )
        )
        val userId = newUser.id!!

        val roles = request.roles.ifEmpty { listOf(RoleEnum.FARMER.name) }
        roles.forEach { roleName -> assignRole(userId, roleName) }

        request.userProfile?.let { profile ->
            roles.forEach { roleName -> createProfileForRole(tenantUuid, userId, roleName, profile) }
        }

        return newUser
    }

    private suspend fun assignRole(userId: UUID, roleName: String) {
        val role = roleRepository.findByName(roleName.uppercase())
        if (role == null) {
            logger.warn("Skipping unknown role '$roleName' during registration of user $userId")
            return
        }
        roleRepository.assignUserRole(userId, role.id!!)
    }

    private suspend fun createProfileForRole(tenantId: UUID, userId: UUID, roleName: String, profile: Any) {
        when (roleName.uppercase()) {
            RoleEnum.FARMER.name -> createFarmerProfile(tenantId, userId, profile)
            RoleEnum.EXTENSION_WORKER.name -> createExtensionWorkerProfile(tenantId, userId, profile)
            RoleEnum.OFFICE_USER.name -> createOfficeUserProfile(tenantId, userId, profile)
        }
    }

    private suspend fun createFarmerProfile(tenantId: UUID, userId: UUID, profile: Any) {
        val fields = objectMapper.convertValue(profile, CreateFarmerProfileRequest::class.java)
        val autoApprove = tenantSettingsRepository.findByTenantId(tenantId)?.autoApproveFarmers ?: false

        val savedFarmer = farmerRepository.create(
            Farmer(
                userId = userId,
                tenantId = tenantId,
                location = fields.location,
                farmSize = fields.farmSize,
                state = fields.state,
                lga = fields.lga,
                profilePicture = fields.profilePicture,
                nin = fields.nin,
                gender = fields.gender,
                householdSize = fields.householdSize,
                dependents = fields.dependents,
                educationLevel = fields.educationLevel,
                landTenure = fields.landTenure,
                farmPhoto = fields.farmPhoto,
                incomeBand = fields.incomeBand,
                supportReceived = fields.supportReceived,
                marketAccess = fields.marketAccess,
                distanceToMarket = fields.distanceToMarket,
                verificationStatus = if (autoApprove) {
                    FarmerVerificationStatus.APPROVED.name
                } else {
                    FarmerVerificationStatus.PENDING.name
                }
            )
        )

        try {
            predictionService.enqueueFarmerPrediction(tenantId.toString(), savedFarmer.userId)
        } catch (e: Exception) {
            logger.error("Failed to enqueue vulnerability prediction for farmer ${savedFarmer.userId}", e)
        }
    }

    private suspend fun createExtensionWorkerProfile(tenantId: UUID, userId: UUID, profile: Any) {
        val fields = objectMapper.convertValue(profile, ExtensionWorkerProfileRequest::class.java)
        val saved = extensionWorkerRepository.create(
            ExtensionWorker(
                userId = userId,
                tenantId = tenantId,
                regionId = fields.regionId,
                activeCases = fields.activeCases ?: 0
            )
        )
        fields.specialtyIds?.forEach { specialtyId ->
            extensionWorkerRepository.assignSpecialty(saved.id!!, specialtyId)
        }
    }

    private suspend fun createOfficeUserProfile(tenantId: UUID, userId: UUID, profile: Any) {
        val fields = objectMapper.convertValue(profile, OfficeUserProfileFields::class.java)
        officeUserProfileRepository.save(
            OfficeUserProfile(
                userId = userId,
                tenantId = tenantId,
                employeeCode = fields.employeeCode,
                jobTitle = fields.jobTitle,
                department = fields.department,
                designation = fields.designation
            )
        )
    }
}

private data class OfficeUserProfileFields(
    val employeeCode: String? = null,
    val jobTitle: String? = null,
    val department: String? = null,
    val designation: String? = null
)
