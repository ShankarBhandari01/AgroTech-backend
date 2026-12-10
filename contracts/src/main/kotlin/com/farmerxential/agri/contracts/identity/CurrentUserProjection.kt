package com.farmerxential.agri.contracts.identity

import java.util.UUID

/**
 * Row shape of `get_current_user_profile()`.
 *
 * The nested columns are jsonb, carried as raw JSON text rather than the driver's `Json` type:
 * every consumer immediately hands them to Jackson, and a driver type here would make `contracts`
 * depend on r2dbc-postgresql.
 */
data class CurrentUserProjection(
    val userId: UUID,
    val email: String?,
    val firstName: String,
    val lastName: String,
    val phone: String,
    val status: String,
    val referenceNo: String?,
    val tenant: String?,
    val roles: String,
    val extensionWorker: String?,
    val farmer: String?,
    val officeProfile: String?,
)
