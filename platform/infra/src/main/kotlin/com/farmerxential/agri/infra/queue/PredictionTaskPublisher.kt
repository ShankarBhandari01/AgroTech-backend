package com.farmerxential.agri.infra.queue

/** Publishes ML prediction jobs onto the queue. Callers depend on this, not the concrete producer. */
interface PredictionTaskPublisher {
    suspend fun publishPredictionJob(jobId: String, tenantId: String, taskType: String, payload: String): Boolean
}
