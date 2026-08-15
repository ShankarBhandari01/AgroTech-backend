package com.farmerxential.agri.modules.field.dto

data class ShiftResponse(
    val id: String,
    val startedAt: String,
    val endedAt: String?,
    val pointCount: Int,
    val open: Boolean
)
