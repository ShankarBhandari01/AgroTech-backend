package com.farmerxential.agri

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.boot.runApplication
import reactor.core.publisher.Hooks

/**
 * `@EnableScheduling` belongs here, not on a service.
 *
 * It used to sit on BatchInferenceCronService and MlHealthMonitorCronService — two arbitrary
 * @Service classes — so every scheduled job in the application (the outbox sweeper, media cleanup,
 * field retention, the stranded-prediction reaper) silently depended on at least one of those two
 * surviving. Deleting the wrong service would have stopped all scheduling with no compile error and
 * no startup warning.
 */
@EnableScheduling
@SpringBootApplication
class AgriApplication

fun main(args: Array<String>) {
    Hooks.enableAutomaticContextPropagation()
    runApplication<AgriApplication>(*args)
}
