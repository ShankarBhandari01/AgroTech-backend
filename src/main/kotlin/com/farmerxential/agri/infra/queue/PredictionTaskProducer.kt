package com.farmerxential.agri.infra.queue

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/**
 * Default [PredictionTaskPublisher]. `internal` so callers can only depend on the interface, not on
 * this class. Depends on the [MlTaskQueue] abstraction, never on the Redisson implementation.
 */
@Component
internal class PredictionTaskProducer(
    private val queue: MlTaskQueue
) : PredictionTaskPublisher {
    private val logger = LoggerFactory.getLogger(PredictionTaskProducer::class.java)

    override suspend fun publishPredictionJob(jobId: String, tenantId: String, taskType: String, payload: String): Boolean {
        logger.info("[QUEUE PRODUCER] Pushing prediction job to queue: JobID=$jobId, Tenant=$tenantId")
        val job = QueueTaskJob(jobId = jobId, tenantId = tenantId, taskType = taskType, payload = payload)
        return queue.enqueueJob(job)
    }
}
