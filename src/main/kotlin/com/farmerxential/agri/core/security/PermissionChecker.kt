package com.farmerxential.agri.core.security

import org.springframework.security.core.Authentication
import reactor.core.publisher.Mono

/**
 * Interface contract for Spring Security SpEL permission and role checking.
 */
interface PermissionChecker {
    fun check(authentication: Authentication, rolesCsv: String, vararg required: String): Mono<Boolean>
    fun hasAny(authentication: Authentication, vararg required: String): Mono<Boolean>
}
