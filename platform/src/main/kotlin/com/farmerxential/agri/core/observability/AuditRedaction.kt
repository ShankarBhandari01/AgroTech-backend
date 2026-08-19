package com.farmerxential.agri.core.observability

/**
 * Deny-by-default field redaction for audit rows. Used by [auditDiff] so a sensitive field cannot
 * reach a stored row because a caller forgot to filter it — the caller supplies field names and
 * accessors, but never decides what gets kept.
 *
 * - Dropped entirely (any casing, anywhere in the name): password, token, secret, authorization,
 *   credential. A field named `passwordHash` matches `password` and is dropped.
 * - Masked to the last four characters: NIN, phone.
 * - Everything else passes through unchanged.
 */
object AuditRedaction {

    private val DROPPED_MARKERS = listOf("password", "token", "secret", "authorization", "credential")
    private val MASKED_MARKERS = listOf("nin", "phone")

    /** True when [fieldName] must never appear in an audit row, regardless of value. */
    fun isDropped(fieldName: String): Boolean {
        val lower = fieldName.lowercase()
        return DROPPED_MARKERS.any { lower.contains(it) }
    }

    /**
     * Masks [value] to its last four characters when [fieldName] is NIN/phone; returns it
     * unchanged otherwise. Only call this for a field that already passed [isDropped] == false.
     */
    fun mask(fieldName: String, value: Any?): Any? {
        if (value == null) return null
        val lower = fieldName.lowercase()
        if (MASKED_MARKERS.none { lower.contains(it) }) return value
        val text = value.toString()
        return if (text.length <= 4) text else "***" + text.takeLast(4)
    }
}
