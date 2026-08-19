package com.farmerxential.agri.contracts.observability

/** deviceType is one of mobile/tablet/desktop/bot/unknown; osName/browserName are display names
 * or "unknown". The raw user-agent string is kept alongside on the row it is derived from —
 * parsers go stale and the original string is the evidence. */
data class UserAgentInfo(
    val deviceType: String,
    val osName: String,
    val browserName: String
)
