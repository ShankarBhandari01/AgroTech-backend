package com.farmerxential.agri.core.utils

import java.util.UUID

/**
 * Client-supplied trace/correlation-id headers (X-Correlation-ID, traceparent) were being fed
 * straight into MDC and logged on every line for the request, and echoed straight back as a
 * response header, with no validation at all. A value like
 * "fake\n2026-01-01 00:00:00 ERROR fake-injected-line" would land in the log output verbatim —
 * classic log injection/forgery (CWE-117). Anything not matching a safe, bounded charset (covers
 * both plain UUIDs and W3C traceparent's hyphen-delimited hex format) is replaced with a freshly
 * generated UUID instead of trusting the client value.
 */
object TraceIdSanitizer {
    private val SAFE_ID_PATTERN = Regex("^[a-zA-Z0-9._-]{1,128}$")

    fun sanitize(raw: String?): String =
        raw?.takeIf { SAFE_ID_PATTERN.matches(it) } ?: UUID.randomUUID().toString()
}
