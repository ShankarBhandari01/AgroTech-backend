package com.farmerxential.agri.contracts.identity

import java.util.UUID

data class UserBrief(
    val id: UUID,
    val firstName: String,
    val lastName: String,
    val email: String?,
    /** Present because notifications choose a channel by what the person can actually be reached on. */
    val phone: String? = null,
    /**
     * Who registered this person. On the brief because more than one feature answers "may this
     * caller read that record" with it. Null for self-registered or seeded, so absence denies.
     */
    val createdBy: UUID? = null,
)
