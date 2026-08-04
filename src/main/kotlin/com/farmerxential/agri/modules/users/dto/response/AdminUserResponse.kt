package com.farmerxential.agri.modules.users.dto.response

import com.farmerxential.agri.modules.auth.domain.model.User
import java.time.LocalDateTime
import java.util.UUID

/** A role as the admin user list needs it — just the name is enough for the directory chip. */
data class RoleBrief(val name: String)

/** Farmer-specific directory summary — present only on rows that have the FARMER role. */
data class FarmerSummary(
    val riskScore: Double,
    val lga: String?,
    val farmCount: Int,
    val verificationStatus: String
)

/** Extension-worker directory summary — present only on rows that have the EXTENSION_WORKER role. */
data class WorkerSummary(
    val regionName: String?,
    val activeCases: Int,
    val specialties: List<String>
)

/**
 * The unified people-directory row: the plain user + their role names, plus OPTIONAL per-type
 * summaries so one directory can show type-aware columns (farmer risk/LGA/plots, worker
 * region/caseload/specialties) without a separate endpoint per type. Summaries are null for rows
 * that don't hold that role, so the same DTO serves every filter.
 */
data class AdminUserResponse(
    val id: UUID?,
    val tenantId: UUID,
    val firstName: String,
    val lastName: String,
    val email: String?,
    val phone: String,
    val address: String?,
    val profilePicture: String?,
    val referenceNo: String?,
    val status: String,
    val createdBy: UUID?,
    val createdAt: LocalDateTime,
    val updatedAt: LocalDateTime,
    val roles: List<RoleBrief>,
    val farmerSummary: FarmerSummary? = null,
    val workerSummary: WorkerSummary? = null
) {
    companion object {
        fun from(
            user: User,
            roleNames: List<String>,
            farmerSummary: FarmerSummary? = null,
            workerSummary: WorkerSummary? = null
        ): AdminUserResponse = AdminUserResponse(
            id = user.id,
            tenantId = user.tenantId,
            firstName = user.firstName,
            lastName = user.lastName,
            email = user.email,
            phone = user.phone,
            address = user.address,
            profilePicture = user.profilePicture,
            referenceNo = user.referenceNo,
            status = user.status,
            createdBy = user.createdBy,
            createdAt = user.createdAt,
            updatedAt = user.updatedAt,
            roles = roleNames.map { RoleBrief(it) },
            farmerSummary = farmerSummary,
            workerSummary = workerSummary
        )
    }
}
