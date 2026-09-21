package com.farmerxential.agri.core.security

import kotlinx.coroutines.reactive.awaitFirstOrNull
import org.springframework.http.HttpStatus
import org.springframework.security.core.context.ReactiveSecurityContextHolder
import org.springframework.web.server.ResponseStatusException

/**
 * Service-layer access to the [CurrentUser] without threading `authentication` through call
 * signatures. Reads the reactive SecurityContext (populated by Spring Security and propagated into
 * the coroutine context for suspend handlers), so it works anywhere inside a request's suspend call
 * chain — but NOT in background jobs (@Scheduled, queue consumers), which have no request context;
 * there [getOrNull] returns null and those code paths must supply identity/tenant explicitly.
 */
object CurrentUserContext {

    /** The caller, or null when there is no authenticated request context (e.g. a background job). */
    suspend fun getOrNull(): CurrentUser? {
        val context = ReactiveSecurityContextHolder.getContext().awaitFirstOrNull() ?: return null
        return CurrentUser.from(context.authentication)
    }

    /** The caller; throws 401 if there is no authenticated user in context. */
    suspend fun get(): CurrentUser =
        getOrNull() ?: throw ResponseStatusException(HttpStatus.UNAUTHORIZED, "No authenticated user in context")
}
