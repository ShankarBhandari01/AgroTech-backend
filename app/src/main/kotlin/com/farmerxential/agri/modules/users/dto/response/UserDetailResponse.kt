package com.farmerxential.agri.modules.users.dto.response

import java.util.UUID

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
