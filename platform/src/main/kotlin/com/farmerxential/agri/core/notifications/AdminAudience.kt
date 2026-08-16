package com.farmerxential.agri.core.notifications

/**
 * The administrators of the tenant a notification concerns, and nobody else.
 *
 * One list rather than a literal per event: an audience that is right on four events and absent on
 * the fifth is how a farmer ends up seeing another holding's risk score, and three of five
 * broadcast sites were in exactly that state before this was written down.
 *
 * There is no farmer portal yet. When there is, a farmer should see alerts about their OWN farm —
 * which role targeting cannot express. The WebSocket session registry already carries the user id,
 * so that is a per-user delivery path, NOT adding FARMER here. Adding FARMER here would show every
 * farmer everyone else's.
 */
internal val ADMIN_AUDIENCE = listOf("ADMIN", "SUPER_ADMIN", "OWNER")
