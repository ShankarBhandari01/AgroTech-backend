package com.farmerxential.agri.core.security

import org.springframework.security.core.Authentication
import reactor.core.publisher.Mono

/**
 * Permission/role checking. The Mono-returning methods back Spring Security SpEL @PreAuthorize
 * (which supplies `authentication`); the suspend overloads are for in-code checks that already hold a
 * [CurrentUser] or want to read the caller from the security context — so services stop threading
 * `authentication`.
 */
interface PermissionChecker {
    fun check(authentication: Authentication, rolesCsv: String, vararg required: String): Mono<Boolean>
    fun hasAny(authentication: Authentication, vararg required: String): Mono<Boolean>

    /** True if [user] holds any of [required] permissions (supports the `resource:*` and `*:*` wildcards). */
    suspend fun hasAny(user: CurrentUser, vararg required: String): Boolean

    /** Like [hasAny], reading the caller from the reactive security context; false if unauthenticated. */
    suspend fun hasAnyCurrent(vararg required: String): Boolean
}
