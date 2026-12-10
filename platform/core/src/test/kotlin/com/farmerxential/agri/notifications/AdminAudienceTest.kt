package com.farmerxential.agri.notifications

import com.farmerxential.agri.core.enums.RoleEnum
import com.farmerxential.agri.core.enums.springAuthority
import com.farmerxential.agri.core.notifications.ADMIN_AUDIENCE
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The audience filter spans four places that must agree on one string, and none of them is checked
 * by the compiler:
 *
 *   JwtTokenProviderImpl  `.claim("roles", roles.map { it.name })`      -> "ADMIN"
 *   JwtDecoderConfig      setAuthorityPrefix("ROLE_")                   -> "ROLE_ADMIN"
 *   AppNotificationWebSocketHandler  authority.removePrefix("ROLE_")    -> "ADMIN"
 *   ADMIN_AUDIENCE        listOf("ADMIN", ...)                          -> "ADMIN"
 *
 * A mismatch anywhere — writing "ROLE_ADMIN" into the audience, renaming a role — does not throw.
 * `Conn.accepts()` simply returns false for every message and the browser sits on a spinner until
 * it times out, which is indistinguishable from the ML service being down.
 */
class AdminAudienceTest {

    @Test
    fun `every audience entry is a real role name, not a Spring authority`() {
        val roleNames = RoleEnum.entries.map { it.name }.toSet()

        ADMIN_AUDIENCE.forEach { audienceEntry ->
            assertTrue(
                audienceEntry in roleNames,
                "\"$audienceEntry\" is not a RoleEnum name — the session's roles are enum names, " +
                    "so this entry can never match and silently drops every notification",
            )
        }
    }

    @Test
    fun `the authority the socket derives is exactly the string the audience is written in`() {
        // What AppNotificationWebSocketHandler does to each granted authority at connect.
        ADMIN_AUDIENCE.forEach { audienceEntry ->
            val role = RoleEnum.valueOf(audienceEntry)
            assertEquals(audienceEntry, role.springAuthority.removePrefix("ROLE_"))
        }
    }

    @Test
    fun `farmers are not in the admin audience`() {
        // Prediction results carry risk scores for a named holding. AdminAudience.kt spells out why
        // widening this is a per-user delivery problem, not a role to add here.
        assertTrue(RoleEnum.FARMER.name !in ADMIN_AUDIENCE)
    }
}
