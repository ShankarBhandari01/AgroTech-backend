package com.farmerxential.agri.modules.auth.dto

import io.r2dbc.postgresql.codec.Json
import java.util.UUID

/** Row shape of get_current_user_profile(); the nested columns are jsonb, deserialized in GetCurrentUserUseCase. */
data class CurrentUserProjection(
    val userId: UUID,
    val email: String?,
    val firstName: String,
    val lastName: String,
    val phone: String,
    val status: String,
    val referenceNo: String?,
    val tenant: Json?,
    val roles: Json,
    val extensionWorker: Json?,
    val farmer: Json?,
    val officeProfile: Json?
)
