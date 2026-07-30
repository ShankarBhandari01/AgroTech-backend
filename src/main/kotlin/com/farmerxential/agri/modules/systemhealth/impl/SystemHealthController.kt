package com.farmerxential.agri.modules.systemhealth.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.systemhealth.SystemHealthApi
import com.farmerxential.agri.modules.systemhealth.dto.response.SystemHealthStatus
import org.springframework.web.bind.annotation.RestController

@RestController
class SystemHealthController : SystemHealthApi {

    private val startTimeMs = System.currentTimeMillis()

    override suspend fun getHealth(): ApiResponse<SystemHealthStatus> {
        val runtime = Runtime.getRuntime()
        val usedMemoryMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
        val uptimeSeconds = (System.currentTimeMillis() - startTimeMs) / 1000

        val health = SystemHealthStatus(
            status = "UP",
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
