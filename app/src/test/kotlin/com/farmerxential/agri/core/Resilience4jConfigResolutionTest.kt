package com.farmerxential.agri.core

import io.github.resilience4j.bulkhead.BulkheadRegistry
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry
import io.github.resilience4j.retry.RetryRegistry
import io.github.resilience4j.springboot3.bulkhead.autoconfigure.BulkheadAutoConfiguration
import io.github.resilience4j.springboot3.circuitbreaker.autoconfigure.CircuitBreakerAutoConfiguration
import io.github.resilience4j.springboot3.retry.autoconfigure.RetryAutoConfiguration
import io.github.resilience4j.springboot3.timelimiter.autoconfigure.TimeLimiterAutoConfiguration
import io.github.resilience4j.timelimiter.TimeLimiterRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import java.time.Duration

/**
 * Guards the deletion of the per-instance `resilience4j.*.instances.<name>.base-config: default`
 * entries from application.yml.
 *
 * Those 80-odd lines were removed on the strength of one library behaviour: a config block named
 * literally `default` is applied to every instance that does not name its own `base-config`, and an
 * instance never listed at all is created on demand from it. If that reading is wrong — or a future
 * upgrade changes it — every breaker in the application silently falls back to Resilience4j's own
 * defaults (sliding window 100, threshold 50, 60s open) and nothing else in the suite notices.
 *
 * This is the only Spring context in the test suite, and it is deliberately tiny: no web layer, no
 * database, no application beans. [ConfigDataApplicationContextInitializer] loads the real
 * application.yml so the assertions below are made against the file that actually ships, which is
 * the entire point — asserting against inline properties would prove nothing about it.
 */
class Resilience4jConfigResolutionTest {

    private val contextRunner = ApplicationContextRunner()
        .withInitializer(ConfigDataApplicationContextInitializer())
        .withConfiguration(
            AutoConfigurations.of(
                CircuitBreakerAutoConfiguration::class.java,
                RetryAutoConfiguration::class.java,
                BulkheadAutoConfiguration::class.java,
                TimeLimiterAutoConfiguration::class.java,
            )
        )

    /** Every name used by a `@CircuitBreaker`/`@Retry`/`@Bulkhead` annotation in the codebase. */
    private val instanceNames = listOf(
        "fastapi-ml", "weather-api", "sentinel2-api",
        "chirps-api", "soilgrids-api", "gdo-api", "nasapower-api",
    )

    @Test
    fun `every circuit breaker resolves to the shared default config`() {
        contextRunner.run { context ->
            val registry = context.getBean(CircuitBreakerRegistry::class.java)
            instanceNames.forEach { name ->
                val config = registry.circuitBreaker(name).circuitBreakerConfig
                assertThat(config.slidingWindowSize).describedAs("%s sliding window", name).isEqualTo(20)
                assertThat(config.minimumNumberOfCalls).describedAs("%s minimum calls", name).isEqualTo(10)
                assertThat(config.failureRateThreshold).describedAs("%s failure rate", name).isEqualTo(50f)
                assertThat(config.permittedNumberOfCallsInHalfOpenState)
                    .describedAs("%s half-open calls", name).isEqualTo(5)
            }
        }
    }

    @Test
    fun `every retry resolves to the shared default config`() {
        contextRunner.run { context ->
            val registry = context.getBean(RetryRegistry::class.java)
            instanceNames.forEach { name ->
                assertThat(registry.retry(name).retryConfig.maxAttempts)
                    .describedAs("%s max attempts", name).isEqualTo(3)
            }
        }
    }

    @Test
    fun `every bulkhead resolves to the shared default config`() {
        contextRunner.run { context ->
            val registry = context.getBean(BulkheadRegistry::class.java)
            instanceNames.forEach { name ->
                assertThat(registry.bulkhead(name).bulkheadConfig.maxConcurrentCalls)
                    .describedAs("%s max concurrent calls", name).isEqualTo(20)
            }
        }
    }

    /**
     * The one genuine per-instance override in the whole block, and the reason the `instances`
     * section cannot be deleted outright: the ML service legitimately needs 30s where every other
     * upstream is capped at 5s.
     */
    @Test
    fun `fastapi-ml keeps its 30s time limit while the rest stay at 5s`() {
        contextRunner.run { context ->
            val registry = context.getBean(TimeLimiterRegistry::class.java)
            assertThat(registry.timeLimiter("fastapi-ml").timeLimiterConfig.timeoutDuration)
                .isEqualTo(Duration.ofSeconds(30))

            (instanceNames - "fastapi-ml").forEach { name ->
                assertThat(registry.timeLimiter(name).timeLimiterConfig.timeoutDuration)
                    .describedAs("%s timeout", name).isEqualTo(Duration.ofSeconds(5))
            }
        }
    }
}
