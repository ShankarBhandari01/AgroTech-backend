package com.farmerxential.agri.infra.queue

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
