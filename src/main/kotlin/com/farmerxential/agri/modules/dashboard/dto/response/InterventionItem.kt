package com.farmerxential.agri.modules.dashboard.dto.response

data class InterventionItem(
    val id: String,
    val title: String,
    val assignedTo: String,
    val interventionType: String,
    val status: String,
    val date: String
)
