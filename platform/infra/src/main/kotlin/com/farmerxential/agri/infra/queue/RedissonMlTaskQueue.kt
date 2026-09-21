package com.farmerxential.agri.infra.queue

import com.fasterxml.jackson.databind.ObjectMapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.redisson.api.RBlockingQueue
import org.redisson.api.RedissonClient
import org.redisson.codec.TypedJsonJacksonCodec
import org.springframework.stereotype.Service
import java.util.concurrent.TimeUnit

/**
 * Redisson (Redis) implementation of [MlTaskQueue]. Kept behind the interface so callers never
 * couple to the broker; the Redis-specific bits (codec, blocking queue) live only here.
 */
@Service
internal class RedissonMlTaskQueue(
    private val redissonClient: RedissonClient,
    objectMapper: ObjectMapper
) : MlTaskQueue {
    private val queueName = "prediction_ml_queue"

    private val queueCodec = TypedJsonJacksonCodec(QueueTaskJob::class.java, objectMapper)

    private fun getQueue(): RBlockingQueue<QueueTaskJob> =
        redissonClient.getBlockingQueue(queueName, queueCodec)

    override suspend fun enqueueJob(job: QueueTaskJob): Boolean = getQueue().offer(job)

    override suspend fun pollJob(timeoutSeconds: Long): QueueTaskJob? =
        withContext(Dispatchers.IO) { getQueue().poll(timeoutSeconds, TimeUnit.SECONDS) }

    override fun getQueueSize(): Int = getQueue().size
}
