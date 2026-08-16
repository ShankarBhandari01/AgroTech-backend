package com.farmerxential.agri.modules.dashboard.dto.response

data class ExtensionWorkerReportItem(
    val id: String,
    val userId: String,
    val name: String,
    val email: String,
    val phone: String,
    val regionId: String,
    val regionName: String,
    val activeCases: Int,
    val specialties: List<String>
)
