package com.farmerxential.agri.modules.auth.domain.model

/**
 * The two stable populations a reference number distinguishes: farmers (end-users) and staff (any
 * operator role). A user's specific role can change, but the population is fixed at creation — so the
 * prefix encodes an immutable fact, not the mutable exact role. Mirrors the V23 backfill's CASE.
 */
enum class UserPopulation(val prefix: String) {
    FARMER("FRM"),
    STAFF("STF");

    companion object {
        private val STAFF_ROLES = setOf("OFFICE_USER", "EXTENSION_WORKER", "ADMIN", "SUPER_ADMIN", "OWNER")

        /** FARMER dominates; else any staff role -> STAFF; else null (guest-only / none). */
        fun fromRoles(roleNames: Collection<String>): UserPopulation? {
            val upper = roleNames.map { it.uppercase() }.toSet()
            return when {
                "FARMER" in upper -> FARMER
                upper.any { it in STAFF_ROLES } -> STAFF
                else -> null
            }
        }
    }
}
