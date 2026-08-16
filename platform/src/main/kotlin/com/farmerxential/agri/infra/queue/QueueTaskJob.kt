package com.farmerxential.agri.infra.queue

data class QueueTaskJob(
    val jobId: String,
    val tenantId: String,
    val taskType: String,
    val payload: String,
    val enqueuedAtMs: Long = System.currentTimeMillis()
)
