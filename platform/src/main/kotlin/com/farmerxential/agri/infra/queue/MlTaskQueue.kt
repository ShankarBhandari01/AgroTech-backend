package com.farmerxential.agri.infra.queue

/** Job envelope placed on the ML task queue. */
data class QueueTaskJob(
    val jobId: String,
    val tenantId: String,
    val taskType: String,
    val payload: String,
    val enqueuedAtMs: Long = System.currentTimeMillis()
)

/**
 * Abstraction over the ML task queue broker. Producers and consumers depend on THIS, never on the
 * Redisson-backed implementation — so the broker can be swapped (Redis -> Kafka/SQS/...) without
 * touching any caller (Dependency Inversion). The concrete [RedissonMlTaskQueue] is the only
 * implementation and stays package-internal-by-convention: nothing outside injects it by class.
 */
interface MlTaskQueue {
    suspend fun enqueueJob(job: QueueTaskJob): Boolean
    suspend fun pollJob(timeoutSeconds: Long = 2): QueueTaskJob?
    fun getQueueSize(): Int
}

/** Publishes ML prediction jobs onto the queue. Callers depend on this, not the concrete producer. */
interface PredictionTaskPublisher {
    suspend fun publishPredictionJob(jobId: String, tenantId: String, taskType: String, payload: String): Boolean
}
