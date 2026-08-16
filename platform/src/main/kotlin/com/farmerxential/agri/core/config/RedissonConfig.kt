package com.farmerxential.agri.core.config

import org.redisson.Redisson
import org.redisson.api.RedissonClient
import org.redisson.config.Config
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class RedissonConfig {

    // spring.data.redis.*, not spring.redis.* — the latter is the Spring Boot 2 name, which
    // application.yml does not define, so it bound to nothing and silently fell back to
    // localhost. Harmless in local dev where Redis really is on localhost; in any deployment
    // where Redis is a separate host the app failed to start on RedisConnectionException.
    @Value("\${spring.data.redis.host:localhost}")
    private lateinit var redisHost: String

    @Value("\${spring.data.redis.port:6379}")
    private var redisPort: Int = 6379

    @Bean
    fun redissonClient(): RedissonClient {
        val config = Config()
        config.useSingleServer()
            .setAddress("redis://$redisHost:$redisPort")
            .setConnectionMinimumIdleSize(5).connectionPoolSize = 20

        return Redisson.create(config)
    }
}
