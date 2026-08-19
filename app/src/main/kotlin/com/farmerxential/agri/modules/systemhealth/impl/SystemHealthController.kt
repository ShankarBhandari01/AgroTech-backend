package com.farmerxential.agri.modules.systemhealth.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.systemhealth.SystemHealthApi
import com.farmerxential.agri.modules.systemhealth.dto.response.SystemHealthStatus
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.info.BuildProperties
import org.springframework.web.bind.annotation.RestController

@RestController
class SystemHealthController(
    // ObjectProvider, not a direct injection: BuildProperties exists only when
    // build-info.properties was generated, which a plain `gradle bootRun` does not do. Requiring it
    // would turn a missing build artefact into a refusal to start.
    private val buildProperties: ObjectProvider<BuildProperties>
) : SystemHealthApi {

    private val startTimeMs = System.currentTimeMillis()

    override suspend fun getHealth(): ApiResponse<SystemHealthStatus> {
        val runtime = Runtime.getRuntime()
        val usedMemoryMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
        val uptimeSeconds = (System.currentTimeMillis() - startTimeMs) / 1000

        val build = buildProperties.getIfAvailable()

        val health = SystemHealthStatus(
            status = "UP",
            version = build?.version,
            commit = build?.get("commit"),
            uptimeSeconds = uptimeSeconds,
            memoryUsageMb = usedMemoryMb,
            activeThreads = Thread.activeCount()
        )

        return ApiResponse(
            success = true,
            message = "System health check OK",
            data = health
        )
    }
}
