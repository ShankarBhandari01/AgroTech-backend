package com.farmerxential.agri.contracts.observability

import org.springframework.http.HttpMethod

/**
 * How a request is interpreted for the record: what it means, whether it is worth keeping, and what
 * it was made from.
 *
 * One interface rather than three because the three answers are always wanted together and always
 * by the same caller. Splitting them gave three types with one implementation each and one consumer
 * between them — indirection whose only effect was that reading the audit filter meant opening four
 * files.
 *
 * It stays an interface, though, because these are judgements rather than mechanism. Which routes
 * map to which verb, and which reads are worth a row at all, are decisions that differ between
 * deployments and compliance regimes — an operator under a strict audit obligation may want every
 * read kept, where another wants only reads of personal data. The audit filter asks; it does not
 * decide.
 *
 * Implementations must not throw. A malformed route or an absent user-agent is ordinary traffic,
 * and an audit row must never be lost because a request was strange.
 */
interface ObservationPolicy {

    /**
     * What the request means, as an action type and the entity it touched — `CREATE` on a `farmer`,
     * `VIEW` on an `intervention`.
     *
     * An unrecognised route must degrade to something rather than fail: a coarse row is worth more
     * than no row.
     */
    fun classify(method: HttpMethod, resourcePath: String): Pair<String, String>

    /**
     * Whether reading [resourcePath] is worth a row.
     *
     * Wrong in either direction costs: too permissive and polling traffic buries the rows somebody
     * needs, on a disk that has to hold ninety days of them; too strict and the read nobody can
     * later prove happened is the one that mattered.
     */
    fun shouldRecordView(resourcePath: String): Boolean

    /** Device, operating system and browser, as far as the user-agent string reveals them. */
    fun describeClient(userAgent: String?): UserAgentInfo
}
