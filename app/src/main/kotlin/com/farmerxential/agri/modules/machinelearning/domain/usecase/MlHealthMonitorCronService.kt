package com.farmerxential.agri.modules.machinelearning.domain.usecase

import com.farmerxential.agri.infra.ml.FastApiMlClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service

@Service
@EnableScheduling
class MlHealthMonitorCronService(
    private val fastApiMlClient: FastApiMlClient
) {
    private val logger = LoggerFactory.getLogger(MlHealthMonitorCronService::class.java)

    // Executes ML service health check every 5 minutes (300000 ms)
    @Scheduled(fixedRate = 300000)
    fun checkMlHealth() {
        logger.info("Performing scheduled ML service health check...")
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val response = fastApiMlClient.getHealth()
                logger.info("ML Health Check : ${response["status"]}")
            } catch (e: Exception) {
                logger.warn("ML Health Check warning: Service degraded (${e.message})")
            }
        }
    }
}
