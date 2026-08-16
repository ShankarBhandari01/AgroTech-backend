package com.farmerxential.agri.modules.tenant.domain.model

/**
 * Slug -> tenant code derivation, kept pure so the runtime create paths and the V22 backfill
 * migration produce codes the same way. A tenant code is 2-6 uppercase alphanumerics, no hyphens
 * (the reference-number format CODE-PREFIX-SEQ splits on '-'), and globally unique.
 */
object TenantCode {
    private val VALID = Regex("^[A-Z0-9]{2,6}$")

    /** Default code from a slug: uppercase, alphanumerics only, first 4 chars. */
    fun defaultFromSlug(slug: String): String =
        slug.uppercase().filter { it.isLetterOrDigit() }.take(4)

    fun isValid(code: String): Boolean = VALID.matches(code)

    /** Deterministic de-duplication suffix: base + n (e.g. "FARM" + 1 -> "FARM1"). */
    fun withSuffix(base: String, n: Int): String = "$base$n"
}
