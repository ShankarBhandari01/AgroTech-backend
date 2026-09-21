package com.farmerxential.agri.modules.auth.domain.model

import java.util.UUID

/**
 * A live activation or reset token, as the domain needs to see it.
 *
 * Deliberately not the entity: the row also carries the token hash, timestamps and audit columns,
 * and redemption cares about none of them. What it needs is who the token belongs to and what it is
 * for — the hash it already has, because the hash is what it looked the token up by.
 */
data class InviteToken(
    val userId: UUID,
    val tenantId: UUID,
    val purpose: String,
)
