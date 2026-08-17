package com.farmerxential.agri.core.config

import org.springframework.context.annotation.Configuration
import org.springframework.core.ReactiveAdapterRegistry
import org.springframework.web.reactive.config.WebFluxConfigurer
import org.springframework.web.reactive.result.method.annotation.ArgumentResolverConfigurer

@Configuration
class WebFluxArgumentResolverConfig : WebFluxConfigurer {
    override fun configureArgumentResolvers(configurer: ArgumentResolverConfigurer) {
        val registry = ReactiveAdapterRegistry.getSharedInstance()
        configurer.addCustomResolver(CurrentTenantArgumentResolver(registry))
        configurer.addCustomResolver(CurrentUserArgumentResolver(registry))
    }
}
