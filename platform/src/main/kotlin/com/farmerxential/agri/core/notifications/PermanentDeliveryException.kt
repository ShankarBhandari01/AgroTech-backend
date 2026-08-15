package com.farmerxential.agri.core.notifications

/** Terminal — malformed address, hard bounce, a 4xx no retry can fix. Goes straight to FAILED. */
class PermanentDeliveryException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
