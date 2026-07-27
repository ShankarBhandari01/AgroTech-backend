package com.farmerxential.agri.core.utils

/**
 * Redacts credential/secret fields before request/response bodies and headers are ever written
 * to a log line. Field matching is substring-based and case-insensitive so it also catches
 * variants like "newPassword", "confirmPassword", "current_password", "x-api-key", etc.
 */
object SensitiveDataSanitizer {
    private val SENSITIVE_FIELD_MARKERS = listOf(
        "password", "passwordhash", "token", "secret", "authorization",
        "refreshtoken", "accesstoken", "apikey", "api_key", "otp", "pin",
        "creditcard", "cardnumber", "cvv", "ssn"
    )

    private val JSON_FIELD_PATTERN = Regex(
        "\"([^\"]*)\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"",
        RegexOption.IGNORE_CASE
    )

    private fun isSensitiveKey(key: String): Boolean {
        val normalized = key.lowercase().replace("_", "").replace("-", "")
        return SENSITIVE_FIELD_MARKERS.any { normalized.contains(it) }
    }

    /** Best-effort redaction of a JSON body string. Falls back to returning it unchanged if empty/blank. */
    fun sanitizeJson(raw: String): String {
        if (raw.isBlank()) return raw
        return JSON_FIELD_PATTERN.replace(raw) { match ->
            val key = match.groupValues[1]
            if (isSensitiveKey(key)) "\"$key\":\"***REDACTED***\"" else match.value
        }
    }

    /** Redacts sensitive HTTP header values (Authorization, Cookie, X-Api-Key, ...). */
    fun sanitizeHeaderValue(headerName: String, value: String): String =
        if (isSensitiveKey(headerName) || headerName.equals("cookie", ignoreCase = true) || headerName.equals("set-cookie", ignoreCase = true)) {
            "***REDACTED***"
        } else {
            value
        }
}
