package com.farmerxential.agri.contracts.tenant

/** What the sign-up returns. Deliberately thin — no ids or tokens for an unapproved org. */
data class TenantSignupResponse(
    val organisationName: String,
    val status: String,
    val message: String,
)
