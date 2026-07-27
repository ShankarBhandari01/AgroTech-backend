package com.farmerxential.agri.infra.queue

import com.fasterxml.jackson.databind.ObjectMapper
import org.redisson.api.RBlockingQueue
import org.redisson.api.RedissonClient
import org.redisson.codec.TypedJsonJacksonCodec
import org.springframework.stereotype.Service
import java.util.concurrent.TimeUnit

data class QueueTaskJob(
    val jobId: String,
    val tenantId: String,
    val taskType: String,
    val payload: String,
    val enqueuedAtMs: Long = System.currentTimeMillis()
)

@Service
class RedissonQueueService(
    private val redissonClient: RedissonClient,
    objectMapper: ObjectMapper
) {
    private val queueName = "prediction_ml_queue"

    // A codec scoped to this one queue (not the RedissonClient's global default — see
    // RedissonConfig) — single-type JSON avoids both Java-serialization's classloader-identity
    // fragility (breaks across Spring Boot DevTools restarts) and generic JsonJacksonCodec's
    // polymorphic "@class" marker requirement (unnecessary when every element is a QueueTaskJob).
    // Must reuse Spring's ObjectMapper (KotlinModule registered) — TypedJsonJacksonCodec's own
    // default ObjectMapper has no Kotlin support and can't construct a data class without it.
    private val queueCodec = TypedJsonJacksonCodec(QueueTaskJob::class.java, objectMapper)

    fun getQueue(): RBlockingQueue<QueueTaskJob> {
        return redissonClient.getBlockingQueue(queueName, queueCodec)
    }

    suspend fun enqueueJob(job: QueueTaskJob): Boolean {
        val queue = getQueue()
        return queue.offer(job)
    }

    suspend fun pollJob(timeoutSeconds: Long = 2): QueueTaskJob? {
        val queue = getQueue()
        return queue.poll(timeoutSeconds, TimeUnit.SECONDS)
    }

    fun getQueueSize(): Int {
        return getQueue().size
    }
}
