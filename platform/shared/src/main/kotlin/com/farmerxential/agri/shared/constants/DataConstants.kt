package com.farmerxential.agri.shared.constants

object DataConstants {
    const val DEFAULT_PAGE_SIZE = 10
    const val MAX_PAGE_SIZE = 100
    const val DEFAULT_TENANT_ID = "default-tenant"
    const val DEFAULT_CURRENCY = "NGN"

    val SUPPORTED_CROPS = listOf("Maize", "Rice", "Cassava", "Sorghum", "Yam", "Wheat", "Soybeans", "Millet")
    val RISK_LEVELS = listOf("LOW", "MEDIUM", "HIGH", "CRITICAL")
}
