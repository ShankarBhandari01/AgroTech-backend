package com.farmerxential.agri.modules.systemhealth.dto.response

import java.time.LocalDateTime

data class SystemHealthStatus(
    val status: String = "UP",
    val uptimeSeconds: Long,
    val memoryUsageMb: Long,
    val activeThreads: Int,
    val timestamp: LocalDateTime = LocalDateTime.now()
)
