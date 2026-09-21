package com.farmerxential.agri.modules.tenant.domain.usecase

import com.farmerxential.agri.modules.tenant.domain.port.TenantRepositoryPort
import org.springframework.stereotype.Component

/**
 * Picks the code a new organisation will carry, and guarantees it is free.
 *
 * There are two ways an organisation comes into existence — an operator creating one from the
 * console, and the public sign-up form — and both have to answer this identically. They were
 * answering it in two identical private copies, in what were then two separate tenant services
 * (since merged into [TenantServiceImpl]). A tenant's code is immutable once issued and is the
 * handle its users and its data are found by, so "identical for now" was the whole risk: the next
 * change to either path silently gives the two routes different rules, and nothing fails until an
 * organisation is created through the wrong one.
 *
 * The shape rules live in the companion below rather than in their own file. They were a separate
 * `TenantCode` object in `domain/model`, which left a pure-function holder with exactly one caller
 * — this class. Same rules, one fewer place to look.
 */
@Component
class TenantCodeAllocator(
    private val tenantRepository: TenantRepositoryPort,
) {

    /**
     * An explicit [requestedCode] must be valid and free; otherwise derive [defaultFromSlug] from
     * [slug] and append the smallest numeric suffix until it is unique.
     *
     * A caller-supplied code that is taken is rejected rather than quietly suffixed: they asked for
     * a specific handle, and handing back a different one is not what they asked for. Derived codes
     * have no such expectation, so those do get a suffix.
     *
     * ponytail: the uniqueness check races a concurrent create — two sign-ups a moment apart can
     * both find the same code free. The unique index on `tenants.code` is what actually holds the
     * line, so the loser gets a constraint violation rather than a duplicate. Retry here if that
     * ever shows up in the logs; it needs two organisations registering in the same instant with
     * the same derived code.
     */
    suspend fun allocate(requestedCode: String?, slug: String): String {
        if (requestedCode != null) {
            require(isValid(requestedCode)) { "Invalid tenant code: $requestedCode" }
            if (tenantRepository.findByCode(requestedCode) != null) {
                throw IllegalArgumentException("Tenant code $requestedCode is already in use")
            }
            return requestedCode
        }

        val base = defaultFromSlug(slug)
        if (tenantRepository.findByCode(base) == null) return base

        var n = 1
        while (tenantRepository.findByCode(withSuffix(base, n)) != null) n++
        return withSuffix(base, n)
    }

    /**
     * What a tenant code *is*, with no database in sight. Kept pure so the runtime create paths and
     * the V22 backfill migration produce codes the same way — V22 re-states these rules in SQL and
     * says so. Uniqueness is deliberately not here: it is not a property of a string, and only the
     * database can answer it.
     *
     * A code is 2-6 uppercase alphanumerics, no hyphens (the reference-number format
     * CODE-PREFIX-SEQ splits on '-'), and globally unique.
     */
    companion object {
        private val VALID = Regex("^[A-Z0-9]{2,6}$")

        /** Default code from a slug: uppercase, alphanumerics only, first 4 chars. */
        fun defaultFromSlug(slug: String): String =
            slug.uppercase().filter { it.isLetterOrDigit() }.take(4)

        fun isValid(code: String): Boolean = VALID.matches(code)

        /** Deterministic de-duplication suffix: base + n (e.g. "FARM" + 1 -> "FARM1"). */
        fun withSuffix(base: String, n: Int): String = "$base$n"
    }
}
