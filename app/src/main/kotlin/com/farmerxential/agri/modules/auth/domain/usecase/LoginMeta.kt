package com.farmerxential.agri.modules.auth.domain.usecase

/**
 * What is known about the client making a sign-in attempt.
 *
 * Both fields are nullable rather than defaulting to "Unknown Device" / "Unknown IP". Those strings
 * were written straight into `ip_address` and `user_agent`, columns that mean "the caller's
 * address" and "the caller's user agent" — so a sign-in record asserted a specific, plausible,
 * untrue address for every request whose real one could not be resolved. A record that says nothing
 * is worth more than one that says something false, and null is how a column says nothing.
 */
data class LoginMeta(val userAgent: String? = null, val ipAddress: String? = null)
