package com.farmerxential.agri.core.dto

data class ApiResponse<T>(
    val success: Boolean = true,
    val message: String,
    val data: T? = null
)
