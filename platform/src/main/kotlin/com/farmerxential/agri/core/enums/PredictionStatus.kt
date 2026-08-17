package com.farmerxential.agri.core.enums

enum class PredictionStatus(val dbValue: String) {
    QUEUED("queued"),
    RUNNING("running"),
    COMPLETED("completed"),
    FAILED("failed")
}
