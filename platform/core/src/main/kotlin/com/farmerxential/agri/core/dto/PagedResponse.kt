package com.farmerxential.agri.core.dto

data class PagedResponse<T>(
    val data: List<T>,
    val page: Int,
    val limit: Int,
    val total: Long
)
