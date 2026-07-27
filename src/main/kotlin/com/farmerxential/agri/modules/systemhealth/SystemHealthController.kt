package com.farmerxential.agri.modules.systemhealth

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.systemhealth.dto.response.SystemHealthStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/health")
class SystemHealthController {

    private val startTimeMs = System.currentTimeMillis()

    @GetMapping
    suspend fun getHealth(): ApiResponse<SystemHealthStatus> {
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
