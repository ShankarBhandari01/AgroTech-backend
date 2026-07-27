package com.farmerxential.agri.core.config

import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.shared.constants.DataConstants
import com.farmerxential.agri.shared.constants.HttpConstants
import org.springframework.core.MethodParameter
import org.springframework.core.ReactiveAdapterRegistry
import org.springframework.web.reactive.BindingContext
import org.springframework.web.reactive.result.method.HandlerMethodArgumentResolverSupport
import org.springframework.web.reactive.result.method.SyncHandlerMethodArgumentResolver
import org.springframework.web.server.ServerWebExchange

class CurrentTenantArgumentResolver(
    reactiveAdapterRegistry: ReactiveAdapterRegistry
) : HandlerMethodArgumentResolverSupport(reactiveAdapterRegistry), SyncHandlerMethodArgumentResolver {

    override fun supportsParameter(parameter: MethodParameter): Boolean {
        return parameter.hasParameterAnnotation(CurrentTenant::class.java) &&
            parameter.parameterType == String::class.java
    }

    override fun resolveArgumentValue(
        parameter: MethodParameter,
        bindingContext: BindingContext,
        exchange: ServerWebExchange
    ): Any {
        val defaultValue = parameter.getParameterAnnotation(CurrentTenant::class.java)?.defaultValue
            ?: DataConstants.DEFAULT_TENANT_ID

        return exchange.request.headers.getFirst(HttpConstants.TENANT_HEADER)
            ?: exchange.request.headers.getFirst(HttpConstants.TENANT_HEADER_LOWERCASE)
            ?: defaultValue
    }
}
