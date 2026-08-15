package com.farmerxential.agri.modules.auth.dto.response

import java.util.UUID

data class PermissionSummary(val id: UUID, val name: String, val description: String?)

data class RoleWithPermissions(
    val id: UUID,
    val name: String,
    val description: String?,
    val permissions: List<PermissionSummary>
)

data class TenantSummary(val id: UUID, val name: String, val slug: String, val status: String, val type: String)

data class RegionSummary(val id: UUID, val name: String, val district: String)

data class SpecialtySummary(val id: UUID, val name: String, val description: String?)

data class ExtensionWorkerProfileSummary(
    val regionId: UUID?,
    val activeCases: Int,
    val region: RegionSummary?,
    val specialties: List<SpecialtySummary>
)

data class FarmerProfileSummary(
    val verificationStatus: String,
    val vulnerabilityScore: Double?,
    val regionId: UUID?,
    val region: RegionSummary?
)

data class OfficeProfileSummary(
    val employeeCode: String?,
    val jobTitle: String?,
    val department: String?,
    val designation: String?
)

/**
 * Backs GET /auth/me. Mirrors the Drizzle `with: { tenant, roles: { role: { rolePermissions:
 * { permission } } }, extensionWorker: { region, specialties: { specialty } }, farmer: { region },
 * officeProfile }` join Nest uses — but assembled in a single Postgres function
 * (get_current_user_profile) rather than N sequential repository calls.
 */
data class CurrentUserResponse(
    val userId: String,
    val email: String?,
    val firstName: String,
    val lastName: String,
    val phone: String,
    val status: String,
    val referenceNo: String?,
    val tenant: TenantSummary?,
    val roles: List<RoleWithPermissions>,
    val extensionWorkerProfile: ExtensionWorkerProfileSummary?,
    val farmerProfile: FarmerProfileSummary?,
    val officeProfile: OfficeProfileSummary?
)
