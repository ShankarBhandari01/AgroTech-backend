package com.farmerxential.agri.contracts.identity

/**
 * Whether someone is currently connected, so a realtime channel can skip people who are not.
 *
 * Deliberately not the session service itself: presence is three verbs, and the websocket layer
 * has no business seeing token rotation or session revocation.
 */
interface UserPresence {
    fun markOnline(tenantId: String, userId: String, connectionId: String)
    fun markOffline(tenantId: String, userId: String, connectionId: String)
}
