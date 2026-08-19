package com.farmerxential.agri.modules.systemhealth.dto.response

import java.time.LocalDateTime

/**
 * [version] and [commit] come from build-info.properties, which the Gradle build generates from the
 * project version and the SHA passed in by the Dockerfile. Nothing here is typed by hand, so a
 * release bump moves what this reports without anyone editing a source file.
 *
 * They are on the health response, not only on /actuator/info, because this is the endpoint the
 * application itself can reach: the frontend shows which API it is talking to, and a support
 * report names a build rather than "the live one".
 *
 * Both are nullable — a build without build-info.properties (a bare `gradle bootRun`) still has to
 * report its health rather than fail to start.
 */
data class SystemHealthStatus(
    val status: String = "UP",
    val version: String? = null,
    val commit: String? = null,
    val uptimeSeconds: Long,
    val memoryUsageMb: Long,
    val activeThreads: Int,
    val timestamp: LocalDateTime = LocalDateTime.now()
)
