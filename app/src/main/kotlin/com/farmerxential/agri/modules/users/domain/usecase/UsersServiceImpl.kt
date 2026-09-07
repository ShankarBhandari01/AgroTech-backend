package com.farmerxential.agri.modules.users.domain.usecase

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.enums.FarmerVerificationStatus
import com.farmerxential.agri.core.enums.RoleEnum
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.core.utils.paginationOffset
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.users.dto.request.RegisterUserRequest
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.users.domain.usecase.RegisterUserUseCase
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerRepositoryPort
import com.farmerxential.agri.modules.users.farmers.dto.request.UpdateFarmerProfileRequest
import com.farmerxential.agri.modules.users.farms.domain.usecase.FarmService
import com.farmerxential.agri.modules.users.extensionagents.domain.port.ExtensionWorkerRepositoryPort
import com.farmerxential.agri.modules.users.officeusers.domain.port.OfficeUserProfileRepositoryPort
import com.farmerxential.agri.modules.roles.domain.port.RoleRepositoryPort
import com.farmerxential.agri.modules.regions.domain.port.RegionRepositoryPort
import com.farmerxential.agri.modules.specialties.domain.port.SpecialtyRepositoryPort
import com.farmerxential.agri.modules.users.dto.response.FarmerSummary
import com.farmerxential.agri.modules.users.dto.response.WorkerSummary
import com.fasterxml.jackson.databind.ObjectMapper
import com.farmerxential.agri.modules.tenant.domain.port.TenantSettingsRepositoryPort
import com.farmerxential.agri.core.utils.PasswordUtils
import com.farmerxential.agri.modules.users.dto.request.ResetUserPasswordRequest
import com.farmerxential.agri.modules.users.dto.request.UpdateUserRequest
import com.farmerxential.agri.modules.users.dto.response.AdminUserResponse
import com.farmerxential.agri.modules.users.dto.response.ExtensionWorkerDetail
import com.farmerxential.agri.modules.users.dto.response.FarmerProfileDetail
import com.farmerxential.agri.modules.users.dto.response.OfficeProfileDetail
import com.farmerxential.agri.modules.users.dto.response.ReviewHistoryEntry
import com.farmerxential.agri.modules.users.dto.response.UserDetailResponse
import com.farmerxential.agri.modules.users.dto.response.UserStatsResponse
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import com.farmerxential.agri.modules.users.farms.dto.response.FarmResponse
import com.farmerxential.agri.modules.users.dto.request.UpdateUserStatusRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.toList
import com.farmerxential.agri.core.notifications.UserAccountStatusChanged
import com.farmerxential.agri.core.notifications.UserInvited
import com.farmerxential.agri.core.security.CurrentUserContext
import com.farmerxential.agri.modules.auth.domain.model.InviteTokenPurpose
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID
import com.farmerxential.agri.modules.media.domain.model.MediaOwner
import com.farmerxential.agri.modules.media.domain.usecase.MediaService
import com.farmerxential.agri.modules.users.domain.displayNamesByIds
import com.farmerxential.agri.modules.users.domain.displayNameOf
import com.farmerxential.agri.core.observability.auditDiff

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
    private val reviewRequests: com.farmerxential.agri.modules.users.farmers.domain.port.FarmerReviewRepositoryPort,
    private val farmService: FarmService,
    private val extensionWorkerRepository: ExtensionWorkerRepositoryPort,
    private val officeUserProfileRepository: OfficeUserProfileRepositoryPort,
    private val regionRepository: RegionRepositoryPort,
    private val specialtyRepository: SpecialtyRepositoryPort,
    private val permissionChecker: com.farmerxential.agri.core.security.PermissionChecker,
    private val deviceSessionService: com.farmerxential.agri.modules.auth.domain.usecase.DeviceSessionService,
    private val mediaService: MediaService,
    private val inviteTokenService: com.farmerxential.agri.modules.auth.domain.usecase.InviteTokenService,
    private val tenantRepository: com.farmerxential.agri.modules.tenant.domain.port.TenantRepositoryPort,
    private val notificationDispatcher: com.farmerxential.agri.core.notifications.NotificationDispatcher,
    private val objectMapper: ObjectMapper,
    private val auditRecorder: com.farmerxential.agri.core.observability.AuditRecorder
) : UsersService {

    private val logger = org.slf4j.LoggerFactory.getLogger(UsersServiceImpl::class.java)

    override suspend fun getUsersForTenant(tenantIdStr: String): Flow<User> {
        val tenantUuid = tenantResolver.resolve(tenantIdStr) ?: return emptyFlow()
        return userRepository.findAllByTenantId(tenantUuid)
    }

    override suspend fun getAllUsersPaginated(
        tenantIdStr: String,
        status: String?,
        role: String?,
        page: Int,
        limit: Int,
        search: String?,
        sortBy: String?,
        minRisk: Double?,
        createdBy: UUID?,
        verificationStatus: String?
    ): PagedResponse<AdminUserResponse> {
        val tenantUuid = tenantResolver.resolve(tenantIdStr)
            ?: return PagedResponse(emptyList(), page, limit, 0)
        val offset = paginationOffset(page, limit)
        // Normalise the role filter: uppercase, and treat "all"/blank as no filter.
        val roleFilter = role?.trim()?.takeIf { it.isNotEmpty() && !it.equals("all", ignoreCase = true) }?.uppercase()
        // sortBy=risk orders farmers by vulnerability_score DESC; minRisk drives the high-risk triage filter.
        // createdBy scopes to one creator; verificationStatus filters the farmer review queue (e.g. PENDING).
        val sortKey = sortBy?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val vStatus = verificationStatus?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        val data = userRepository.findAllByTenantFiltered(
            tenantUuid,
            status,
            roleFilter,
            search,
            sortKey,
            minRisk,
            createdBy,
            vStatus,
            limit,
            offset
        ).toList()
        val total =
            userRepository.countAllByTenantFiltered(tenantUuid, status, roleFilter, search, minRisk, createdBy, vStatus)

        // Enrich each row with its role names in ONE batched query (userId -> [roleName]) rather
        // than a per-user lookup — so the directory's Roles column isn't empty.
        val userIds = data.mapNotNull { it.id }
        val rolesByUser: Map<UUID, List<String>> = if (userIds.isNotEmpty()) {
            roleRepository.findRoleNamesByUserIds(userIds).toList()
                .groupBy({ it.first }, { it.second })
        } else {
            emptyMap()
        }
        // Type-aware summaries so ONE directory can show farmer risk/LGA/plots and worker
        // region/caseload/specialties inline — reusing the same repos the ranked-farmers and
        // workers-report
        // views use. Only fetched for the roles a row actually has, and the per-row
        // lookups run CONCURRENTLY across the page (each R2DBC call takes its own pooled connection),
        // so page latency is bounded by the slowest row, not the sum of every row's queries.
        val farmerSummaries = HashMap<UUID, FarmerSummary>()
        val workerSummaries = HashMap<UUID, WorkerSummary>()
        coroutineScope {
            data.mapNotNull { user ->
                val uid = user.id ?: return@mapNotNull null
                val userRoles = rolesByUser[uid] ?: emptyList()
                async {
                    val farmerSummary = if (userRoles.contains(RoleEnum.FARMER.name)) {
                        val farmer = farmerRepository.findByUserId(uid)
                        // farms.farmer_profile_id references farmer_profiles.user_id, so the user id IS the key.
                        val farms = farmService.listFarmsForFarmer(uid)
                        FarmerSummary(
                            riskScore = farmer?.vulnerabilityScore ?: 0.0,
                            lga = farms.firstOrNull { !it.lga.isNullOrBlank() }?.lga,
                            farmCount = farms.size,
                            verificationStatus = farmer?.verificationStatus ?: "PENDING"
                        )
                    } else null
                    val workerSummary = if (userRoles.contains(RoleEnum.EXTENSION_WORKER.name)) {
                        val worker = extensionWorkerRepository.findByUserId(uid)
                        val regionName = worker?.regionId?.let { regionRepository.findById(it)?.name }
                        val specialtyNames = worker?.id?.let { wid ->
                            extensionWorkerRepository.findSpecialtyIdsForWorker(wid).toList()
                                .mapNotNull { specialtyRepository.findById(it)?.name }
                        } ?: emptyList()
                        WorkerSummary(
                            regionName = regionName,
                            activeCases = worker?.activeCases ?: 0,
                            specialties = specialtyNames
                        )
                    } else null
                    Triple(uid, farmerSummary, workerSummary)
                }
            }.awaitAll().forEach { (uid, farmerSummary, workerSummary) ->
                farmerSummary?.let { farmerSummaries[uid] = it }
                workerSummary?.let { workerSummaries[uid] = it }
            }
        }

        // Batched exactly like the roles above: one query for whoever registered anybody on this
        // page, rather than a lookup per row.
        val creatorNames = userRepository.displayNamesByIds(data.map { it.createdBy })

        val enriched = data.map { user ->
            AdminUserResponse.from(
                user,
                rolesByUser[user.id] ?: emptyList(),
                farmerSummary = user.id?.let { farmerSummaries[it] },
                workerSummary = user.id?.let { workerSummaries[it] },
                createdByName = user.createdBy?.let { creatorNames[it] }
            )
        }
        return PagedResponse(enriched, page, limit, total)
    }

    override suspend fun getUserStats(tenantIdStr: String): UserStatsResponse {
        val tenantUuid = tenantResolver.resolve(tenantIdStr)
            ?: return UserStatsResponse(0, 0, 0, emptyMap(), 0)
        // One consolidated query (single table scan) returns every card's count keyed by metric,
        // instead of a dozen concurrent COUNT round-trips. `disabled` already excludes farmers awaiting
        // review (see the query); those surface under pendingReview.
        val c = userRepository.getUserStatsCounts(tenantUuid)
        val byRole = RoleEnum.entries.map { it.name }
            .associateWith { roleName -> c["role:$roleName"] ?: 0L }
            .filterValues { it > 0 }
        return UserStatsResponse(
            total = c["total"] ?: 0,
            active = c["active"] ?: 0,
            disabled = c["disabled"] ?: 0,
            byRole = byRole,
            pendingReview = c["pendingReview"] ?: 0
        )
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

    override suspend fun getUserDetail(tenantIdStr: String, userId: UUID): UserDetailResponse {
        val user = getUserById(tenantIdStr, userId)
        val roles = roleRepository.findRoleNamesByUserId(userId).toList()

        // Load each profile the user actually has (all nullable — a user may hold none, one, or many).
        val farmerEntity = farmerRepository.findByUserId(userId)
        val farmer = farmerEntity?.let { fp ->
            val farms: List<FarmResponse> = farmService.listFarmsForFarmer(userId)
            FarmerProfileDetail(
                gender = fp.gender,
                nin = fp.nin,
                dateOfBirth = fp.dateOfBirth,
                householdSize = fp.householdSize,
                dependents = fp.dependents,
                educationLevel = fp.educationLevel,
                incomeBand = fp.incomeBand,
                supportReceived = fp.supportReceived,
                marketAccess = fp.marketAccess,
                verificationStatus = fp.verificationStatus,
                rejectionReason = fp.rejectionReason,
                farms = farms,
            )
        }

        val extension = extensionWorkerRepository.findByUserId(userId)?.let { w ->
            val specialtyIds =
                w.id?.let { extensionWorkerRepository.findSpecialtyIdsForWorker(it).toList() } ?: emptyList()
            ExtensionWorkerDetail(regionId = w.regionId, activeCases = w.activeCases, specialtyIds = specialtyIds)
        }

        val office = officeUserProfileRepository.findByUserId(userId)?.let { o ->
            OfficeProfileDetail(
                employeeCode = o.employeeCode,
                jobTitle = o.jobTitle,
                department = o.department,
                designation = o.designation
            )
        }

        // Asked only for a farmer: farmer_review_requests holds no row for a worker or an office
        // user, so for them this would be a guaranteed miss on every profile open.
        //
        // The whole trail, not just the latest row. A farmer rejected once and approved after
        // correction has two decisions and one status, and the profile is where somebody asks what
        // actually happened — which the status column can never answer.
        val reviewHistory = if (farmerEntity == null) emptyList() else {
            val requests = reviewRequests.findAllByFarmer(userId, REVIEW_HISTORY_LIMIT).toList()
            // One lookup for every submitter and reviewer across the trail, rather than two per row.
            val names = userRepository.displayNamesByIds(
                requests.flatMap { listOf(it.submittedBy, it.reviewedBy) }
            )
            requests.map { r ->
                ReviewHistoryEntry(
                    status = r.status,
                    rejectionReason = r.rejectionReason,
                    submittedByName = r.submittedBy?.let { names[it] },
                    reviewedByName = r.reviewedBy?.let { names[it] },
                    reviewedAt = r.reviewedAt,
                    submittedAt = r.createdAt
                )
            }
        }

        // Derived from the trail rather than queried again — findAllByFarmer orders newest first
        // with the same key findLatestByFarmer used, so the head IS the latest decision.
        val reviewedByName = reviewHistory.firstOrNull { it.reviewedByName != null }?.reviewedByName

        // Farm pictures DO ship: FarmResponse.farmPhoto (plus photoLat/photoLng/photoVerified) rides
        // in `farmer.farms[]`, which farmService.listFarmsForFarmer built above. A farm photo belongs
        // to a plot, not to the person, so there is no second copy to add at this level.
        //
        // Verification documents are deliberately NOT inlined. This endpoint needs users:read, while
        // GET /files/documents/{userId} is gated on farmers:review — somebody's NIN slip and land
        // title are a narrower privilege than their profile. Returning them here would hand every
        // caller of this endpoint the identity papers the separate route exists to protect, so the
        // gate would be widened by accident rather than by decision.
        return UserDetailResponse(
            id = user.id,
            firstName = user.firstName,
            lastName = user.lastName,
            email = user.email,
            phone = user.phone,
            address = user.address,
            state = user.state,
            lga = user.lga,
            profilePicture = user.profilePicture,
            referenceNo = user.referenceNo,
            status = user.status,
            roles = roles,
            createdByName = userRepository.displayNameOf(user.createdBy),
            reviewedByName = reviewedByName,
            reviewHistory = reviewHistory,
            farmer = farmer,
            extensionWorker = extension,
            officeProfile = office,
        )
    }


    /**
     * Notifies the account's creator that its status changed.
     *
     * Silent in three cases, each on purpose: nobody created this user (a self-registration has no
     * one to tell), the status did not actually change (a PATCH that re-sends the current value is
     * not an event), and the creator is the person making the change — an admin does not need to be
     * told about the button they just pressed.
     */
    private suspend fun notifyCreatorOfStatusChange(before: User, after: User) {
        val creatorId = after.createdBy ?: return
        if (before.status == after.status) return
        if (creatorId == CurrentUserContext.getOrNull()?.userId) return
        val userId = after.id ?: return

        runCatching {
            notificationDispatcher.dispatch(
                UserAccountStatusChanged(
                    tenantId = after.tenantId,
                    userId = userId,
                    userName = listOf(after.firstName, after.lastName).joinToString(" ").trim()
                        .ifBlank { "A user you registered" },
                    status = after.status,
                    creatorId = creatorId
                )
            )
        }.onFailure {
            logger.warn("Could not notify creator $creatorId that user $userId became ${after.status}", it)
        }
    }


    override suspend fun createUser(
        tenantIdHeader: String,
        request: RegisterUserRequest<*>,
        draftId: UUID?,
        ownerId: UUID?,
        idempotencyKey: String?
    ): User {
        val user = registerUserUseCase.execute(request, tenantIdHeader, draftId, ownerId, idempotencyKey)

        // Deliberately AFTER execute() returns, never inside it. execute() is @Transactional, and
        // publishing from within would invite a user that a later rollback deletes. The usual fix,
        // @TransactionalEventListener(AFTER_COMMIT), does NOT work on R2DBC: it binds to the
        // thread-local TransactionSynchronizationManager while reactive transactions keep their
        // state in the Reactor context, so the phase never fires. Please do not "tidy" this.
        //
        // Failure to invite must not fail the creation: the account exists either way, and the
        // outbox records what went wrong so an admin can see it and resend.
        runCatching { inviteNewUser(user, request.roles) }
            .onFailure { logger.error("Could not issue invite for user ${user.id}: ${it.message}", it) }

        auditUser(user, "CREATE", null)
        return user
    }

    override suspend fun resendInvite(tenantIdStr: String, userId: UUID) {
        // getUserById is tenant-scoped and 404s on a miss, so an admin cannot mint an activation
        // link for a user in somebody else's tenant by guessing an id.
        val user = getUserById(tenantIdStr, userId)
        // Roles are irrelevant here, unlike on create: an admin asking to resend has decided this
        // person needs a link, and refusing on role would leave them with no way to send one.
        inviteUser(user)
    }

    /**
     * Staff only. A FARMER created in the field goes through pending review, and
     * [RegisterUserUseCase] disables the account until it is approved — an activation link they
     * cannot yet use would read as a broken account. Farmers also frequently have no email, so the
     * invite would land as a NO_CHANNEL failure for the common case rather than the exception.
     */
    private suspend fun inviteNewUser(user: User, roles: List<String>) {
        if (roles.all { it.equals(RoleEnum.FARMER.name, ignoreCase = true) }) return
        inviteUser(user)
    }

    private suspend fun inviteUser(user: User) {
        val userId = user.id ?: return
        val token = inviteTokenService.issue(
            tenantId = user.tenantId,
            userId = userId,
            purpose = InviteTokenPurpose.ACTIVATION,
            createdBy = CurrentUserContext.getOrNull()?.userId
        )
        notificationDispatcher.dispatch(
            UserInvited(
                tenantId = user.tenantId,
                userId = userId,
                firstName = user.firstName,
                activationToken = token.rawToken,
                expiresAt = token.expiresAt.toInstant(),
                organizationName = tenantRepository.findById(user.tenantId)?.name ?: "your organisation"
            )
        )
    }

    @Transactional
    override suspend fun updateUser(
        tenantIdStr: String,
        userId: UUID,
        request: UpdateUserRequest,
        actor: com.farmerxential.agri.core.security.CurrentUser?
    ): User {
        val user = getUserById(tenantIdStr, userId)

        val actorRoles = actor?.roles ?: emptySet()
        val isExtensionWorker = "EXTENSION_WORKER" in actorRoles
        val isAdmin = actorRoles.any { it == "ADMIN" || it == "SUPER_ADMIN" || it == "OWNER" }

        if (isExtensionWorker && !isAdmin) {
            if (actor == null || user.createdBy != actor.userId) {
                throw org.springframework.security.access.AccessDeniedException("Extension workers can only edit farmers they created.")
            }
        }

        // A changed avatar comes in as a new upload key — adopt it so the GC sweep won't reclaim it.
        if (request.profilePicture != null)
            mediaService.promote(request.profilePicture, MediaOwner.USER, userId)

        val updated = user.copy(
            firstName = request.firstName ?: user.firstName,
            lastName = request.lastName ?: user.lastName,
            phone = request.phone ?: user.phone,
            address = request.address ?: user.address,
            state = request.state ?: user.state,
            lga = request.lga ?: user.lga,
            profilePicture = request.profilePicture ?: user.profilePicture
        )
        // Only the fields that actually differ are written (and updatedAt is stamped there, which is
        // why the copy above no longer sets it). A null in the request means "unchanged", so an edit
        // to one field no longer rewrites — and cannot clobber — the ten the user never touched.
        val saved = userRepository.saveChanged(user, updated)
        // The diff is built from an explicit field map, never from the repository's MUTABLE_COLUMNS
        // — that map contains passwordHash, and reusing it here would write password hashes into a
        // 90-day audit table while looking like careful reuse. auditDiff drops such fields anyway;
        // this is the second lock on the same door.
        auditUser(saved, "UPDATE", auditDiff(user, saved, DIFFED_USER_FIELDS))

        // Role reconciliation: assign any newly-selected roles. Roles left out are intentionally NOT
        // revoked here — removing a role keeps its profile + data; access revocation is a separate action.
        val actorId = actor?.userId
        val currentRoles = roleRepository.findRoleNamesByUserId(userId).toList().map { it.uppercase() }.toSet()
        val requestedRoles = request.roles?.map { it.uppercase() }?.toSet() ?: currentRoles
        val newlyAdded = requestedRoles - currentRoles
        // Privilege-escalation guard — PERMISSION-DRIVEN, mirroring createUser: a non-admin editor may
        // only ADD roles their permissions allow (farmers:create → FARMER; users:create → EXTENSION_WORKER,
        // OFFICE_USER; users:manage/admin → any). Anything beyond that is 403. Removing/keeping roles is fine.
        if (newlyAdded.isNotEmpty()) {
            val isAdminActor = isAdmin ||
                    (actor != null && permissionChecker.hasAny(actor, "users:manage"))
            if (!isAdminActor) {
                val allowed = mutableSetOf<String>()
                if (actor != null) {
                    if (permissionChecker.hasAny(actor, "farmers:create", "farmers:manage")) {
                        allowed.add(RoleEnum.FARMER.name)
                    }
                    if (permissionChecker.hasAny(actor, "users:create")) {
                        allowed.add(RoleEnum.EXTENSION_WORKER.name)
                        allowed.add(RoleEnum.OFFICE_USER.name)
                    }
                }
                val disallowed = newlyAdded - allowed
                if (disallowed.isNotEmpty()) {
                    throw org.springframework.security.access.AccessDeniedException(
                        "You may add: ${
                            allowed.joinToString(", ").ifEmpty { "no roles" }
                        }. Not permitted: ${disallowed.joinToString(", ")}."
                    )
                }
            }
        }
        newlyAdded.forEach { roleName ->
            // user.tenantId, not the caller's: the role must come from the tenant the user being
            // edited belongs to. Resolving by name alone linked them to another tenant's role.
            roleRepository.findByTenantIdAndName(user.tenantId, roleName)?.id
                ?.let { roleId -> roleRepository.assignUserRole(userId, roleId) }
        }

        // The merged profile blob updates each profile the user already has, OR creates one for a role
        // that was just added (create-on-role-add). Existence-based, so it also self-heals a role that
        // somehow has no profile row yet.
        request.userProfile?.let { blob ->
            val existingFarmer = farmerRepository.findByUserId(userId)
            val existingWorker = extensionWorkerRepository.findByUserId(userId)
            val existingOffice = officeUserProfileRepository.findByUserId(userId)

            // --- Farmer profile (demographics + farms) ---
            if (existingFarmer != null) {
                val profileReq = objectMapper.convertValue(blob, UpdateFarmerProfileRequest::class.java)

                if (isExtensionWorker && !isAdmin && existingFarmer.verificationStatus == FarmerVerificationStatus.APPROVED.name) {
                    throw org.springframework.security.access.AccessDeniedException("Extension workers cannot edit approved farmers.")
                }
                // If an extension worker edits a rejected profile, force it back to PENDING (admins bypass).
                val resolvedStatus = if (isExtensionWorker && !isAdmin) {
                    when (existingFarmer.verificationStatus) {
                        FarmerVerificationStatus.REJECTED.name -> FarmerVerificationStatus.PENDING.name
                        else -> existingFarmer.verificationStatus
                    }
                } else {
                    profileReq.verificationStatus ?: existingFarmer.verificationStatus
                }

                // Same adoption as at registration: documents added or replaced during an edit —
                // which is exactly what a farmer corrects after a rejection — must be claimed, or
                // the staging sweep takes them a day later.
                registerUserUseCase.adoptDocuments(profileReq.verificationDocuments, userId)

                farmerRepository.update(
                    existingFarmer.copy(
                        nin = profileReq.nin ?: existingFarmer.nin,
                    gender = profileReq.gender ?: existingFarmer.gender,
                    dateOfBirth = profileReq.dateOfBirth?.let { java.time.LocalDate.parse(it).atStartOfDay() }
                        ?: existingFarmer.dateOfBirth,
                    householdSize = profileReq.householdSize ?: existingFarmer.householdSize,
                    dependents = profileReq.dependents ?: existingFarmer.dependents,
                    educationLevel = profileReq.educationLevel ?: existingFarmer.educationLevel,
                    incomeBand = profileReq.incomeBand ?: existingFarmer.incomeBand,
                    supportReceived = profileReq.supportReceived ?: existingFarmer.supportReceived,
                    marketAccess = profileReq.marketAccess ?: existingFarmer.marketAccess,
                    distanceToMarket = profileReq.distanceToMarket ?: existingFarmer.distanceToMarket,
                    verificationStatus = resolvedStatus,
                    updatedAt = java.time.LocalDateTime.now()
                ))
                profileReq.farms?.let { farms ->
                    farmService.saveFarmsForFarmer(
                        userId,
                        existingFarmer.tenantId,
                        farms
                    )
                }
            } else if (RoleEnum.FARMER.name in requestedRoles) {
                // Edit-time create-on-role-add: create the farmer profile but DON'T run new-registration
                // onboarding (no account disable, no pending-review alert) on an existing user.
                registerUserUseCase.createProfileForRole(
                    user.tenantId,
                    userId,
                    RoleEnum.FARMER.name,
                    blob,
                    actorId,
                    newRegistration = false
                )
            }

            // --- Extension-worker profile (region, active cases, specialties) ---
            if (existingWorker != null) {
                val regionId = (blob["regionId"] as? String)?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                    ?: existingWorker.regionId
                val activeCases = (blob["activeCases"] as? Number)?.toInt() ?: existingWorker.activeCases
                extensionWorkerRepository.update(
                    existingWorker.copy(
                        regionId = regionId,
                        activeCases = activeCases,
                        updatedAt = java.time.LocalDateTime.now()
                    )
                )
                // Bulk-replace specialties with exactly the submitted set (only when the field is present).
                (blob["specialtyIds"] as? List<*>)?.let { raw ->
                    val ids =
                        raw.mapNotNull { item -> (item as? String)?.let { s -> runCatching { UUID.fromString(s) }.getOrNull() } }
                    existingWorker.id?.let { workerId -> extensionWorkerRepository.replaceSpecialties(workerId, ids) }
                }
            } else if (RoleEnum.EXTENSION_WORKER.name in requestedRoles) {
                registerUserUseCase.createProfileForRole(
                    user.tenantId,
                    userId,
                    RoleEnum.EXTENSION_WORKER.name,
                    blob,
                    actorId
                )
            }

            // --- Office-user profile (job fields) ---
            if (existingOffice != null) {
                officeUserProfileRepository.save(
                    existingOffice.copy(
                        employeeCode = (blob["employeeCode"] as? String) ?: existingOffice.employeeCode,
                        jobTitle = (blob["jobTitle"] as? String) ?: existingOffice.jobTitle,
                        department = (blob["department"] as? String) ?: existingOffice.department,
                        designation = (blob["designation"] as? String) ?: existingOffice.designation,
                        updatedAt = java.time.LocalDateTime.now()
                    )
                )
            } else if (RoleEnum.OFFICE_USER.name in requestedRoles) {
                registerUserUseCase.createProfileForRole(
                    user.tenantId,
                    userId,
                    RoleEnum.OFFICE_USER.name,
                    blob,
                    actorId
                )
            }
        }

        return saved
    }

    override suspend fun updateUserStatus(tenantIdStr: String, userId: UUID, request: UpdateUserStatusRequest): User {
        val user = getUserById(tenantIdStr, userId)
        return userRepository.saveChanged(user, user.copy(status = request.status)).also { saved ->
            // Disabling an account is one of the few actions someone comes to the audit log
            // specifically to find, so it gets its own verb rather than reading as a generic update.
            auditUser(saved, "STATUS_CHANGE", auditDiff(user, saved, mapOf("status" to { u: User -> u.status })))

            // Tell whoever registered this person that their account changed hands under them.
            //
            // Dispatched here rather than from the controller — the rule about publishing from
            // OUTSIDE the transactional method exists because a reactive AFTER_COMMIT hook never
            // fires, and this method is deliberately NOT @Transactional: saveChanged has already
            // committed by the time this line runs, so there is no rollback that could un-say it.
            //
            // Best-effort: disabling an account must not fail because the notification did.
            notifyCreatorOfStatusChange(user, saved)
        }
    }
    @Transactional
    override suspend fun resetUserPassword(tenantIdStr: String, userId: UUID, request: ResetUserPasswordRequest) {
        // getUserById is tenant-scoped and 404s on a miss, so an admin cannot reset a password in
        // some other tenant by guessing an id.
        val user = getUserById(tenantIdStr, userId)
        // Writes password_hash alone — a reset can no longer resurrect stale values for the profile
        // fields that happened to be in the row when it was read.
        userRepository.saveChanged(user, user.copy(passwordHash = PasswordUtils.hashPassword(request.newPassword)))

        // That a reset happened, never any part of what it set. There is no diff here on purpose:
        // the only field that changed is one that must never reach an audit row in any form.
        auditUser(user, "PASSWORD_RESET", null)

        // The old credential's sessions must not survive the reset — otherwise anyone already
        // logged in with the compromised password keeps their access, which is usually the exact
        // thing the reset is meant to stop. Access tokens still live until they expire; the
        // refresh tokens this kills are what stops them being renewed.
        deviceSessionService.revokeAllSessionsForUser(userId.toString())
    }

    override suspend fun deleteUser(
        tenantIdStr: String,
        userId: UUID,
        actor: com.farmerxential.agri.core.security.CurrentUser?
    ) {
        val user = getUserById(tenantIdStr, userId)

        // Deleting yourself is never a legitimate admin action, and with a single admin it strands
        // the tenant with no way back in — there is no self-service password reset or re-registration
        // path (register requires an existing tenant AND an authenticated caller).
        if (actor != null && actor.userId == userId) {
            throw org.springframework.security.access.AccessDeniedException("You cannot delete your own account.")
        }

        // The platform owner is not an ordinary directory row. Losing the last SUPER_ADMIN leaves
        // nobody able to manage roles, permissions or other admins.
        val targetRoles = roleRepository.findRoleNamesByUserId(userId).toList()
        if (RoleEnum.SUPER_ADMIN.name in targetRoles) {
            throw org.springframework.security.access.AccessDeniedException("Platform super admins cannot be deleted.")
        }

        userRepository.delete(user)
        // After this returns there is no row left to resolve a name from, which is exactly when
        // somebody asks who was deleted.
        auditUser(user, "DELETE", null)
    }

    /**
     * Best-effort by contract: an account change must not fail because the record of it could not
     * be written. The label is the person's name and email, captured now — a deleted user's row is
     * gone, and an audit entry reading "Deleted user 7830aa3f-…" answers nobody's question.
     */
    private suspend fun auditUser(user: User, actionType: String, changes: String?) {
        runCatching {
            auditRecorder.recordChange(
                entityType = "user",
                entityLabel = listOfNotNull(
                    "${user.firstName.orEmpty()} ${user.lastName.orEmpty()}".trim().ifBlank { null },
                    user.email,
                ).joinToString(" · "),
                actionType = actionType,
                resourceId = user.id?.toString(),
                changes = changes,
            )
        }.onFailure { logger.warn("Failed to audit $actionType for user ${user.id}: ${it.message}") }
    }

    private companion object {
        /**
         * Named explicitly rather than derived, and deliberately excludes anything credential-shaped.
         * auditDiff drops password/token/secret fields regardless of what is passed, so this is
         * defence in depth rather than the only guard.
         */
        /**
         * How many verification rounds the profile shows. Farmers reach two or three; the cap is
         * there so a pathological correction loop cannot return unbounded rows to a screen.
         */
        const val REVIEW_HISTORY_LIMIT = 20

        val DIFFED_USER_FIELDS = mapOf<String, (User) -> Any?>(
            "firstName" to { u -> u.firstName },
            "lastName" to { u -> u.lastName },
            "email" to { u -> u.email },
            "phone" to { u -> u.phone },
            "status" to { u -> u.status },
        )
    }
}
