package com.farmerxential.agri.contracts.identity

import java.util.UUID

data class UserBrief(
    val id: UUID,
    val firstName: String,
    val lastName: String,
    val email: String?,
    /** Present because notifications choose a channel by what the person can actually be reached on. */
    val phone: String? = null,
)
