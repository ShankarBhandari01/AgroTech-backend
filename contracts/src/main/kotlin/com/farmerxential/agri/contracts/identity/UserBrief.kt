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
     * Who registered this person, when anyone did.
     *
     * Here because "may this caller read that subject's record" is answered the same way in more
     * than one feature, and the alternative was for each to import the users module to ask — which
     * closes the loop `users -> auth -> audit -> users`. A creator id is identity, not user
     * management, so it belongs on the brief rather than behind a second lookup.
     *
     * Null for anyone self-registered or seeded, which is never a match, so absence denies.
     */
    val createdBy: UUID? = null,
)
