package com.farmerxential.agri.core.security

import com.farmerxential.agri.core.enums.RoleEnum
import jakarta.annotation.PostConstruct
import org.springframework.stereotype.Component

/**
 * Fails application startup if any role token in [Authz] isn't a real [RoleEnum] value — so the
 * const authorization strings can never silently drift from the enum.
 */
@Component
class AuthzRoleValidator {
    @PostConstruct
    fun validate() {
        val validRoles = RoleEnum.entries.map { it.name }.toSet()
        val unknown = Authz.ALL_ROLE_GROUPS
            .flatMap { it.split(",") }
            .map { it.trim() }
            .filter { it.isNotEmpty() && it !in validRoles }
            .distinct()
        require(unknown.isEmpty()) {
            "Authz references role(s) not in RoleEnum: $unknown (valid: $validRoles)"
        }
    }
}
