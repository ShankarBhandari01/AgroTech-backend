package com.farmerxential.agri.modules.users.data.repository

import io.r2dbc.postgresql.codec.Json
import java.util.UUID

/**
 * Raw row shape of `get_current_user_profile()`.
 *
 * Separate from the contract's CurrentUserProjection so the driver's [Json] stays in the data
 * layer; the adapter converts it to the JSON text every caller actually parses.
 */
data class CurrentUserProfileRow(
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
    val officeProfile: Json?,
)
