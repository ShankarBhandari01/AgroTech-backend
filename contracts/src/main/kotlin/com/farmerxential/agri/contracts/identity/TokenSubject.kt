package com.farmerxential.agri.contracts.identity

import java.util.UUID

/** Who an access token is being minted for, on refresh. */
data class TokenSubject(val userId: UUID, val tenantId: UUID, val email: String?)
