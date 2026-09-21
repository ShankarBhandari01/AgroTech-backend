package com.farmerxential.agri.modules.auth.dto.request

/**
 * Deliberately thin. It says the account is ready, and nothing about who it belongs to: this
 * endpoint is public, so anything identifying here would be readable by whoever holds the link.
 */
data class ActivateAccountResponse(
    val activated: Boolean,
    val message: String
)
