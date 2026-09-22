package com.farmerxential.agri.contracts.identity

import java.time.OffsetDateTime

/**
 * A freshly minted activation or reset link.
 *
 * [rawToken] exists here and in the rendered message and nowhere else — only its hash is stored,
 * so it can never be recovered afterwards.
 */
data class IssuedInvite(val rawToken: String, val expiresAt: OffsetDateTime)
