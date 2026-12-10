package com.farmerxential.agri.modules.users.farmers.domain.usecase.impl

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.enums.RoleEnum
import com.farmerxential.agri.core.security.CurrentUserContext
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.core.utils.paginationOffset
import com.farmerxential.agri.modules.users.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.users.dto.request.RegisterUserRequest
import com.farmerxential.agri.modules.users.domain.usecase.RegisterUserUseCase
import com.farmerxential.agri.modules.users.farmers.domain.model.Farmer
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerRepositoryPort
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerReviewRepositoryPort
import com.farmerxential.agri.modules.users.farmers.domain.usecase.FarmerService
import com.farmerxential.agri.modules.users.farmers.dto.response.RankedFarmerResponse
import com.farmerxential.agri.modules.users.farmers.dto.response.RankedFarmerRow
import com.farmerxential.agri.modules.users.farmers.dto.request.UpdateFarmerStatusRequest
import com.farmerxential.agri.modules.users.farms.domain.usecase.FarmService
import com.farmerxential.agri.modules.users.farms.dto.response.FarmResponse
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.toList
import com.farmerxential.agri.modules.users.domain.displayNamesByIds
import com.farmerxential.agri.core.observability.AuditRecorder
import com.farmerxential.agri.core.observability.auditDiff
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDateTime
import java.util.UUID

@Service
class FarmerServiceImpl(
    private val farmerRepository: FarmerRepositoryPort,
    private val reviewRequests: FarmerReviewRepositoryPort,
    private val tenantResolver: TenantResolver,
    private val registerUserUseCase: RegisterUserUseCase,
    private val userRepository: UserRepositoryPort,
    private val farmService: FarmService,
    private val objectMapper: ObjectMapper,
    private val auditRecorder: AuditRecorder
) : FarmerService {

    private val logger = LoggerFactory.getLogger(FarmerServiceImpl::class.java)

    override suspend fun getRankedFarmers(tenantIdStr: String, page: Int, limit: Int): Flow<Farmer> {
        val tenantUuid = tenantResolver.resolve(tenantIdStr) ?: return emptyFlow()
        val offset = paginationOffset(page, limit)
        return farmerRepository.findRankedFarmersByTenant(tenantUuid, limit, offset)
    }

    override suspend fun getRankedFarmersPaginated(
        tenantIdStr: String,
        page: Int,
        limit: Int,
        lga: String?,
        verificationStatus: String?,
        minRiskScore: Double?,
        createdBy: UUID?
    ): PagedResponse<RankedFarmerResponse> {
        val tenantUuid = tenantResolver.resolve(tenantIdStr)
            ?: return PagedResponse(emptyList(), page, limit, 0)
        val offset = paginationOffset(page, limit)
        val rows = farmerRepository.findFilteredRankedFarmersWithUser(
            tenantId = tenantUuid,
            lga = lga,
            verificationStatus = verificationStatus,
            minRiskScore = minRiskScore,
            createdBy = createdBy,
            limit = limit,
            offset = offset
        ).toList()

        // One query for the whole page, not one per row. This is the review queue's "submitted by"
        // column, and a reviewer triaging fifty pending farmers would otherwise cost fifty lookups.
        val submitterNames = userRepository.displayNamesByIds(rows.map { it.createdBy })
        val rankedData = rows.map { it.toResponse(submitterNames[it.createdBy]) }

        val total = farmerRepository.countFilteredRankedFarmers(tenantUuid, lga, verificationStatus, minRiskScore, createdBy)
        return PagedResponse(rankedData, page, limit, total)
    }

    override suspend fun getFarmerByUserId(userId: UUID): Farmer {
        val farmer = farmerRepository.findByUserId(userId)
            ?: throw IllegalArgumentException("Farmer profile not found for user ID: $userId")
        // Attach the farmer's plots so the profile "Farms" tab has them (the profile model itself is
        // person-only; farms live in their own table).
        return farmer.copy(farms = farmService.listFarmsForFarmer(userId))
    }

    /**
     * Turns a raw query row into the API DTO, parsing the row's `farms` JSON text (from the query's
     * json_agg) into a typed List<FarmResponse>. R2DBC can only hand back that column as a String —
     * the parse must happen here, not in the mapper.
     */
    private fun RankedFarmerRow.toResponse(createdByName: String? = null): RankedFarmerResponse = RankedFarmerResponse(
        id = id,
        userId = userId,
        firstName = firstName,
        lastName = lastName,
        email = email,
        phone = phone,
        address = address,
        profilePicture = profilePicture,
        nin = nin,
        gender = gender,
        dateOfBirth = dateOfBirth,
        householdSize = householdSize,
        dependents = dependents,
        educationLevel = educationLevel,
        incomeBand = incomeBand,
        shocksExperienced = shocksExperienced,
        supportReceived = supportReceived,
        marketAccess = marketAccess,
        distanceToMarket = distanceToMarket,
        vulnerabilityScore = vulnerabilityScore,
        verificationStatus = verificationStatus,
        rejectionReason = rejectionReason,
        createdBy = createdBy,
        createdByName = createdByName,
        createdAt = createdAt,
        updatedAt = updatedAt,
        status = status.lowercase().replaceFirstChar { it.uppercase() },
        farms = farms?.let {
            runCatching { objectMapper.readValue<List<FarmResponse>>(it) }.getOrDefault(emptyList())
        } ?: emptyList()
    )

    @Transactional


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
        val saved = farmerRepository.update(updated)

        // Closes the queue entry in the SAME transaction as the profile it decides. Split them and
        // a rollback leaves a farmer marked APPROVED with a request still sitting in the queue, or
        // the reverse — and the two screens that read them would disagree with no way to tell which
        // is right. A replayed decision closes nothing and is a no-op (see closeOpen).
        reviewRequests.close(
            farmerId = profile.userId,
            status = saved.verificationStatus,
            rejectionReason = saved.rejectionReason,
            // Null in a background context, which is exactly what the column then means: nobody
            // recorded. Better than attributing the decision to whoever happens to be handy.
            reviewedBy = CurrentUserContext.getOrNull()?.userId
        )

        // Keep the account status in lock-step with the verification decision: approving a pending farmer
        // activates the account (it was disabled at registration); rejecting keeps it disabled.
        val newUserStatus = when (request.status.uppercase()) {
            "APPROVED" -> "active"
            "REJECTED" -> "disabled"
            else -> null
        }
        if (newUserStatus != null) {
            userRepository.findById(profile.userId)?.let { userRepository.saveChanged(it, it.copy(status = newUserStatus)) }
        }

        // The row this whole feature exists for. AuditLogWebFilter would otherwise record
        // "PATCH farmers/<uuid>", which answers none of the questions anyone asks of an audit
        // trail: who was approved, by whom, and from what state.
        //
        // The classifier deliberately returns REVIEW for this route, because the outcome is in the
        // request body and a filter must never read bodies. Here the outcome is simply known.
        val reviewer = runCatching {
            val name = userRepository.findById(profile.userId)
                ?.let { "${it.firstName} ${it.lastName}".trim() }
                ?.takeIf { it.isNotBlank() }
            auditRecorder.recordChange(
                entityType = "farmer",
                // Captured now, not resolved by join later: this row must still read as evidence
                // after the farmer is deleted, and a join would return nothing at exactly that point.
                entityLabel = name ?: "Farmer $farmerId",
                actionType = if (request.status.equals("REJECTED", ignoreCase = true)) "REJECT" else "APPROVE",
                resourceId = farmerId.toString(),
                changes = auditDiff(
                    profile,
                    saved,
                    mapOf(
                        "verificationStatus" to { f: Farmer -> f.verificationStatus },
                        "rejectionReason" to { f: Farmer -> f.rejectionReason },
                    ),
                ),
            )
        }
        // Audit is fire-and-forget by contract: a farmer's approval must not fail because the
        // record of it could not be written. The failure is logged, not propagated.
        reviewer.onFailure { logger.warn("Failed to record the review of farmer $farmerId: ${it.message}") }

        return saved
    }
}
