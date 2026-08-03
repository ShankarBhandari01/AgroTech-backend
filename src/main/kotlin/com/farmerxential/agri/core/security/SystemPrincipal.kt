package com.farmerxential.agri.core.security

import java.util.UUID

/**
 * The platform's own identity for work that runs OUTSIDE a request — scheduled jobs, queue
 * consumers, batch inference. Such code has no security context, so [CurrentUserContext.get] throws
 * there by design (it must never silently fall back to some user). When a background task needs to
 * call an API that expects a [CurrentUser], it passes an explicit system identity from here instead.
 *
 * The system user id is an all-zeros sentinel — recognisable in audit trails and guaranteed not to
 * collide with a real user. The tenant is always explicit: background work states which tenant it
 * acts for; there is no ambient default.
 */
object SystemPrincipal {
    val SYSTEM_USER_ID: UUID = UUID(0L, 0L)
    const val SYSTEM_ROLE: String = "SYSTEM"

    /** A [CurrentUser] representing the platform acting within [tenantId]. */
    fun forTenant(tenantId: String): CurrentUser = CurrentUser(
        userId = SYSTEM_USER_ID,
        tenantId = tenantId,
        email = null,
        roles = setOf(SYSTEM_ROLE),
        sessionId = null,
    )

    fun isSystem(user: CurrentUser): Boolean = user.userId == SYSTEM_USER_ID
}
