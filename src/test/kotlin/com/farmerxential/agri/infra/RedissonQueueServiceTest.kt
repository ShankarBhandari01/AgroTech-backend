package com.farmerxential.agri.infra

import com.farmerxential.agri.infra.queue.QueueTaskJob
import com.farmerxential.agri.infra.queue.RedissonQueueService
import com.fasterxml.jackson.databind.ObjectMapper
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.redisson.api.RBlockingQueue
import org.redisson.api.RedissonClient

class RedissonQueueServiceTest {

    private lateinit var redissonClient: RedissonClient
    private lateinit var queue: RBlockingQueue<QueueTaskJob>
    private lateinit var queueService: RedissonQueueService

    @BeforeEach
    fun setUp() {
        redissonClient = mockk()
        queue = mockk(relaxed = true)
        queueService = RedissonQueueService(redissonClient, ObjectMapper())
    }

    @Test
    fun `enqueueJob adds QueueTaskJob to Redisson queue`() = runTest {
        // Arrange
        val job = QueueTaskJob(
            jobId = "job-queue-100",
            tenantId = "tenant-1",
            taskType = "COLDSTART_COORDINATES",
            payload = "{}"
        )

        every { redissonClient.getBlockingQueue<QueueTaskJob>("prediction_ml_queue", any()) } returns queue
        every { queue.offer(job) } returns true

        // Act
        val result = queueService.enqueueJob(job)

        // Assert
        assertTrue(result)
    }
}
