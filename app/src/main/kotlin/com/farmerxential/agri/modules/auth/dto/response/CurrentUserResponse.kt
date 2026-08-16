package com.farmerxential.agri.modules.auth.dto.response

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
