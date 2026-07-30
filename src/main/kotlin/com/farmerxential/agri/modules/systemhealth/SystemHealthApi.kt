package com.farmerxential.agri.modules.systemhealth

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.systemhealth.dto.response.SystemHealthStatus
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping

@Tag(name = "System Health", description = "System health readiness probe, memory utilization, and uptime telemetry")
@RequestMapping("/health")
interface SystemHealthApi {

    @Operation(summary = "Get system health status and runtime metrics")
    @GetMapping
    suspend fun getHealth(): ApiResponse<SystemHealthStatus>
}
