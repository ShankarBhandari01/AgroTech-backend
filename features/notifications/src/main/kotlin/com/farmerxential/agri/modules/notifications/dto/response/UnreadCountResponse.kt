package com.farmerxential.agri.modules.notifications.dto.response

/** An object rather than a bare number, so a later addition (per-severity counts) is not a breaking change. */
data class UnreadCountResponse(val count: Long)
