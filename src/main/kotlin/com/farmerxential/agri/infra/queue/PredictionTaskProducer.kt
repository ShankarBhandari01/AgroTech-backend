package com.farmerxential.agri.infra.queue

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

@Component
class PredictionTaskProducer(
    private val queueService: RedissonQueueService
) {
    private val logger = LoggerFactory.getLogger(PredictionTaskProducer::class.java)

    suspend fun publishPredictionJob(jobId: String, tenantId: String, taskType: String, payload: String): Boolean {
        logger.info("[QUEUE PRODUCER] Pushing prediction job to Redisson queue: JobID=$jobId, Tenant=$tenantId")
        val job = QueueTaskJob(
            jobId = jobId,
            tenantId = tenantId,
            taskType = taskType,
            payload = payload
        )
        return queueService.enqueueJob(job)
    }
}
