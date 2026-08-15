package com.farmerxential.agri.modules.users.dto.response

import com.farmerxential.agri.modules.users.farms.dto.response.FarmResponse
import java.time.LocalDateTime
import java.util.UUID

/**
 * The full, edit-ready view of a user: identity + residential address + all role-specific profiles
 * (nested under the keys the User Management wizard hydrates from — `farmer`, `extensionWorker`,
 * `officeProfile`). Unlike the paginated list row, this loads each profile the user actually has,
 * including a farmer's farm plots, so the edit wizard round-trips instead of starting blank.
 */
data class UserDetailResponse(
    val id: UUID?,
    val firstName: String,
    val lastName: String,
    val email: String?,
    val phone: String,
    val address: String?,
    val state: String?,
    val lga: String?,
    val profilePicture: String?,
    val referenceNo: String?,
    val status: String,
    val roles: List<String>,
    val farmer: FarmerProfileDetail? = null,
    val extensionWorker: ExtensionWorkerDetail? = null,
    val officeProfile: OfficeProfileDetail? = null,
)

data class FarmerProfileDetail(
    val gender: String?,
    val nin: String?,
    val dateOfBirth: LocalDateTime?,
    val householdSize: Int?,
    val dependents: Int?,
    val educationLevel: String?,
    val incomeBand: String?,
    val supportReceived: String?,
    val marketAccess: String?,
    val verificationStatus: String,
    val farms: List<FarmResponse>,
)

data class ExtensionWorkerDetail(
    val regionId: UUID?,
    val activeCases: Int,
    val specialtyIds: List<UUID>,
)

data class OfficeProfileDetail(
    val employeeCode: String?,
    val jobTitle: String?,
    val department: String?,
    val designation: String?,
)
