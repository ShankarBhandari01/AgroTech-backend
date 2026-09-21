package com.farmerxential.agri.infra.database.config

import com.farmerxential.agri.infra.database.config.TenantScopedConnectionFactory
import io.r2dbc.spi.ConnectionFactory
import org.springframework.beans.factory.config.BeanPostProcessor
import org.springframework.context.annotation.Configuration

/**
 * Wraps whatever `ConnectionFactory` Boot built — pool settings, driver, credentials and all —-
 * rather than defining one, so `spring.r2dbc.*` stays the single place any of that is configured.
 */
@Configuration
class TenantScopedConnectionFactoryConfig : BeanPostProcessor {
    override fun postProcessAfterInitialization(bean: Any, beanName: String): Any =
        if (bean is ConnectionFactory && bean !is TenantScopedConnectionFactory) {
            TenantScopedConnectionFactory(bean)
        } else {
            bean
        }
}
