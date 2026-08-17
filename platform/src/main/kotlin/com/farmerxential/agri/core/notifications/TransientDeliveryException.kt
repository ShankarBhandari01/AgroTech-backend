package com.farmerxential.agri.core.notifications

/** Retryable — network, 5xx, throttling. The outbox backs off and tries again. */
class TransientDeliveryException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
