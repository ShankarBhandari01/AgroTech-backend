package com.farmerxential.agri.core.config

import com.farmerxential.agri.core.security.CurrentUser
import org.springframework.core.MethodParameter
import org.springframework.core.ReactiveAdapterRegistry
import org.springframework.http.HttpStatus
import org.springframework.security.core.Authentication
import org.springframework.web.reactive.BindingContext
import org.springframework.web.reactive.result.method.HandlerMethodArgumentResolverSupport
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.server.ServerWebExchange
import reactor.core.publisher.Mono
import java.security.Principal

/**
 * Injects a [CurrentUser] into any controller method that declares one — matched by TYPE, so no
 * annotation is needed (`suspend fun foo(user: CurrentUser)`). Reads the authenticated principal from
 * the reactive security context and maps it once. A request with no usable JWT fails 401, so
 * `CurrentUser` should only be declared on authenticated endpoints.
 */
class CurrentUserArgumentResolver(
    reactiveAdapterRegistry: ReactiveAdapterRegistry
) : HandlerMethodArgumentResolverSupport(reactiveAdapterRegistry) {

    override fun supportsParameter(parameter: MethodParameter): Boolean =
        parameter.parameterType == CurrentUser::class.java

    override fun resolveArgument(
        parameter: MethodParameter,
        bindingContext: BindingContext,
        exchange: ServerWebExchange
    ): Mono<Any> =
        exchange.getPrincipal<Principal>()
            .flatMap { principal ->
                val user = CurrentUser.from(principal as? Authentication)
                if (user != null) Mono.just(user as Any)
                else Mono.error(ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required"))
            }
            .switchIfEmpty(Mono.error(ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required")))
}
