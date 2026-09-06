package com.farmerxential.agri.modules.users.domain.usecase

import kotlinx.coroutines.flow.toList
import jakarta.validation.ConstraintViolationException
import com.farmerxential.agri.core.enums.FarmerVerificationStatus
import com.farmerxential.agri.core.enums.RoleEnum
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.users.officeusers.domain.model.OfficeUserProfile
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.auth.domain.usecase.ReferenceNumberService
import com.farmerxential.agri.modules.users.officeusers.dto.request.OfficeUserProfileFields
import com.farmerxential.agri.modules.users.dto.request.RegisterUserRequest
import com.farmerxential.agri.contracts.tenant.TenantDirectory
import com.farmerxential.agri.modules.users.extensionagents.domain.model.ExtensionWorker
import com.farmerxential.agri.modules.users.extensionagents.domain.port.ExtensionWorkerRepositoryPort
import com.farmerxential.agri.modules.users.extensionagents.dto.request.ExtensionWorkerProfileRequest
import com.farmerxential.agri.modules.users.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerRepositoryPort
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerReviewRepositoryPort
import com.farmerxential.agri.modules.users.farmers.dto.request.UpdateFarmerProfileRequest
import com.farmerxential.agri.modules.users.farms.domain.usecase.FarmService
import com.farmerxential.agri.contracts.prediction.FarmerPredictionQueue
import com.farmerxential.agri.modules.roles.domain.port.RoleRepositoryPort
import com.farmerxential.agri.modules.users.officeusers.domain.port.OfficeUserProfileRepositoryPort
import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException
import java.util.UUID
import com.farmerxential.agri.modules.media.domain.model.MediaOwner
import com.farmerxential.agri.modules.media.domain.usecase.MediaService
import java.util.Locale.getDefault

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
    private val tenantDirectory: TenantDirectory,
    private val farmerRepository: FarmerRepositoryPort,
    private val reviewRequests: FarmerReviewRepositoryPort,
    private val farmService: FarmService,
    private val extensionWorkerRepository: ExtensionWorkerRepositoryPort,
    private val officeUserProfileRepository: OfficeUserProfileRepositoryPort,
    private val predictionQueue: FarmerPredictionQueue,
    private val mediaService: com.farmerxential.agri.modules.media.domain.usecase.MediaService,
    private val eventPublisher: org.springframework.context.ApplicationEventPublisher,
    private val referenceNumberService: ReferenceNumberService,
    private val objectMapper: ObjectMapper,
    private val validator: jakarta.validation.Validator,
    private val registrationDrafts: com.farmerxential.agri.modules.users.drafts.domain.port.RegistrationDraftRepositoryPort,
    private val idempotencyKeys: com.farmerxential.agri.modules.users.idempotency.domain.port.IdempotencyKeyRepositoryPort
) {
    private val logger = LoggerFactory.getLogger(RegisterUserUseCase::class.java)
    private val passwordEncoder = BCryptPasswordEncoder()

    /**
     * 256 bits from a CSPRNG, hashed and immediately forgotten — it is never returned, logged or
     * shown. Not `Math.random()`, which is what the browser used to generate these with: V8's
     * xorshift128+ is not a CSPRNG and its state is recoverable from a handful of outputs.
     */
    private fun unguessablePlaceholder(): String {
        val bytes = ByteArray(32)
        java.security.SecureRandom().nextBytes(bytes)
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    /**
     * [draftId] and [idempotencyKey] are both optional and independent. The draft is spent so a
     * stale tab cannot submit the same unfinished registration twice; the key makes a retried
     * request return the farmer the first attempt created instead of a second farmer. Both are
     * checked inside this transaction, so a rollback releases them and the operator can try again.
     */
    @Transactional
    suspend fun execute(
        request: RegisterUserRequest<*>,
        tenantIdHeader: String,
        draftId: UUID? = null,
        ownerId: UUID? = null,
        idempotencyKey: String? = null
    ): User {
        val tenantUuid = tenantResolver.resolve(tenantIdHeader)
            ?: throw IllegalArgumentException("Unknown tenant: $tenantIdHeader")

        // Idempotency first, and before any writes: a replay must return the original farmer rather
        // than meet the draft guard's "already submitted", which would be true but useless — the
        // caller wants the person, not a verdict on their retry.
        if (idempotencyKey != null && ownerId != null) {
            val alreadyCreated = claimRegistration(
                keys = idempotencyKeys,
                tenantId = tenantUuid,
                ownerId = ownerId,
                key = idempotencyKey,
                requestHash = requestFingerprint(objectMapper.writeValueAsString(request))
            )
            if (alreadyCreated != null) {
                return userRepository.findById(alreadyCreated)
                    ?: throw ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "This registration was already completed, but the account no longer exists"
                    )
            }
        }

        if (draftId != null && ownerId != null) {
            spendDraft(registrationDrafts, draftId, tenantUuid, ownerId)
        }

        if (userRepository.findByTenantIdAndEmail(tenantUuid, request.email) != null) {
            throw IllegalArgumentException("Email already in use")
        }
        if (userRepository.findByTenantIdAndPhone(tenantUuid, request.phone) != null) {
            throw IllegalArgumentException("Phone number is already in use")
        }

        val createdByUuid = request.createdBy?.let {
            try {
                UUID.fromString(it)
            } catch (e: Exception) {
                null
            }
        }

        val roles = request.roles.ifEmpty { listOf(RoleEnum.FARMER.name) }
        // Memorable per-user reference number, allocated inside this transaction (null for guests).
        val referenceNo = referenceNumberService.generate(tenantUuid, roles)
        val newUser = userRepository.save(
            User(
                tenantId = tenantUuid,
                firstName = request.firstName,
                lastName = request.lastName,
                email = request.email.lowercase(getDefault()),
                phone = request.phone,
                address = request.address,
                state = request.state,
                lga = request.lga,
                profilePicture = request.profilePicture,
                referenceNo = referenceNo,
                // No password supplied means an invite is coming: set an unguessable placeholder so
                // the account is never left open, and so nobody — including whoever created it —
                // holds a working credential for it. The activation link replaces this.
                passwordHash = passwordEncoder.encode(request.password ?: unguessablePlaceholder()),
                createdBy = createdByUuid
            )
        )
        val userId = newUser.id!!
        // Adopt the staged user-level profile-picture upload (no-op for a blank value / legacy URL).
        // Attributed to the user it depicts, which is what lets the authenticity check notice the
        // same portrait turning up on a second person.
        mediaService.promote(request.profilePicture, MediaOwner.USER, userId)

        roles.forEach { roleName -> assignRole(tenantUuid, userId, roleName) }

        request.userProfile?.let { profile ->
            roles.forEach { roleName -> createProfileForRole(tenantUuid, userId, roleName, profile, createdByUuid) }
        }

        // Last, and in the same transaction: the key now answers a replay with this farmer. Recorded
        // before the profile work would mean a retry could be handed a user whose farmer profile the
        // rollback took away.
        if (idempotencyKey != null && ownerId != null) {
            idempotencyKeys.recordResult(tenantUuid, REGISTRATION_ENDPOINT, idempotencyKey, userId)
        }

        return newUser
    }

    private suspend fun assignRole(tenantUuid: UUID, userId: UUID, roleName: String) {
        // Scoped to the user's OWN tenant. Unscoped, a role name resolved to whichever tenant
        // happened to own it, silently linking a new organisation's user to another tenant's role.
        val role = roleRepository.findByTenantIdAndName(tenantUuid, roleName.uppercase())
        if (role == null) {
            logger.warn("Skipping unknown role '$roleName' during registration of user $userId")
            return
        }
        roleRepository.assignUserRole(userId, role.id!!)
    }

    /**
     * Public so the edit flow can create a role's profile when that role is newly assigned to an
     * existing user (create-on-role-add).
     *
     * [newRegistration] gates the new-farmer onboarding side effects (disable the account until
     * approval + publish the pending-review alert). It is true only for a genuinely new user coming
     * through [execute]; the edit flow passes false so adding a FARMER role to an already-existing
     * (possibly active, multi-role) user never disables their account or fires a spurious review alert.
     */
    suspend fun createProfileForRole(
        tenantId: UUID,
        userId: UUID,
        roleName: String,
        profile: Any,
        createdByUuid: UUID?,
        newRegistration: Boolean = true
    ) {
        when (roleName.uppercase()) {
            RoleEnum.FARMER.name -> createFarmerProfile(tenantId, userId, profile, createdByUuid, newRegistration)
            RoleEnum.EXTENSION_WORKER.name -> createExtensionWorkerProfile(tenantId, userId, profile)
            RoleEnum.OFFICE_USER.name -> createOfficeUserProfile(tenantId, userId, profile)
        }
    }

    private suspend fun createFarmerProfile(
        tenantId: UUID,
        userId: UUID,
        profile: Any,
        createdByUuid: UUID?,
        newRegistration: Boolean = true
    ) {
        val fields = objectMapper.convertValue(profile, UpdateFarmerProfileRequest::class.java)
        val violations = validator.validate(fields)
        if (violations.isNotEmpty()) {
            throw ConstraintViolationException(violations)
        }
        var autoApprove = tenantDirectory.policyFor(tenantId)?.autoApproveFarmers ?: false
        if (!autoApprove && createdByUuid != null) {
            // roles table stores bare names (ADMIN/SUPER_ADMIN/OWNER); the ROLE_ prefix only exists on
            // JWT authorities (see JwtDecoderConfig), so match the unprefixed name here.
            val creatorRoles = roleRepository.findRoleNamesByUserId(createdByUuid).toList().map { it.uppercase() }
            if (creatorRoles.any { it == "ADMIN" || it == "SUPER_ADMIN" || it == "OWNER" }) {
                autoApprove = true
            }
        }

        val savedFarmer = farmerRepository.create(
            Farmer(
                userId = userId,
                tenantId = tenantId,
                nin = fields.nin,
                gender = fields.gender,
                dateOfBirth = fields.dateOfBirth?.let { java.time.LocalDate.parse(it).atStartOfDay() },
                householdSize = fields.householdSize,
                dependents = fields.dependents,
                educationLevel = fields.educationLevel,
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

        // Persist each land plot from the nested farms array into the farms table (1:N).
        fields.farms?.takeIf { it.isNotEmpty() }?.let { farms ->
            farmService.saveFarmsForFarmer(savedFarmer.userId, tenantId, farms)
        }

        try {
            predictionQueue.enqueueFarmerPrediction(tenantId.toString(), savedFarmer.userId)
        } catch (e: Exception) {
            logger.error("Failed to enqueue vulnerability prediction for farmer ${savedFarmer.userId}", e)
        }

        // A pending (non-auto-approved) farmer's account stays DISABLED until an admin approves — so it
        // can't be used before verification. Approval flips it back to active (see updateVerificationStatus).
        // Only for a NEW registration: never downgrade an existing (possibly active, multi-role) account
        // just because a farmer profile was added to it during an edit.
        if (!autoApprove && newRegistration) {
            userRepository.findById(userId)?.let { userRepository.saveChanged(it, it.copy(status = "disabled")) }
        }

        // A farmer that wasn't auto-approved needs admin review — put them in the queue, and publish
        // a domain event; the @EventListener (see PredictionEvents) turns it into a realtime,
        // admin-targeted notification.
        // Skipped for edit-time create-on-role-add (an admin is already acting on the record).
        //
        // The queue row is written INSIDE this transaction, unlike the notification: it is the
        // record that this registration asked for a review, so a rollback must take it with the
        // farmer it describes. Not wrapped in runCatching for the same reason — a registration that
        // silently never reaches the queue is worse than one that fails loudly.
        if (!autoApprove && newRegistration) {
            reviewRequests.open(tenantId = tenantId, farmerId = savedFarmer.userId, submittedBy = createdByUuid)

            try {
                val name = userRepository.findById(userId)?.let { "${it.firstName} ${it.lastName}".trim() }
                eventPublisher.publishEvent(
                    com.farmerxential.agri.core.events.FarmerPendingReviewEvent(
                        farmerId = savedFarmer.userId.toString(),
                        tenantId = tenantId.toString(),
                        farmerName = name?.takeIf { it.isNotBlank() } ?: "New farmer"
                    )
                )
            } catch (e: Exception) {
                logger.error("Failed to publish FarmerPendingReviewEvent for ${savedFarmer.userId}", e)
            }
        }
    }

    private suspend fun createExtensionWorkerProfile(tenantId: UUID, userId: UUID, profile: Any) {
        val fields = objectMapper.convertValue(profile, ExtensionWorkerProfileRequest::class.java)
        val violations = validator.validate(fields)
        if (violations.isNotEmpty()) {
            throw ConstraintViolationException(violations)
        }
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
        val violations = validator.validate(fields)
        if (violations.isNotEmpty()) {
            throw ConstraintViolationException(violations)
        }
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
