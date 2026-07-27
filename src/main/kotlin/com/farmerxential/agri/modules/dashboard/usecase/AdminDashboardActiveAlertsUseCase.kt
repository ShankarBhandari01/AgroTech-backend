package com.farmerxential.agri.modules.dashboard.usecase

import com.farmerxential.agri.modules.dashboard.dto.response.ActiveAlertItem
import org.springframework.stereotype.Component

@Component
class AdminDashboardActiveAlertsUseCase {
    // TODO: backed by static demo data, matching Nest's own shared/constants/data.ts source.
    // Real implementation requires an `alerts` table + `regions` table, neither of which exist yet.
    suspend fun execute(tenantId: String): List<ActiveAlertItem> {
        return listOf(
            ActiveAlertItem("alert-1", "PEST_OUTBREAK", "HIGH", "Fall Armyworm threat reported in Yola LGA", "Adamawa"),
            ActiveAlertItem("alert-2", "DROUGHT_STRESS", "MEDIUM", "NDVI drop below 0.35 in Chikun LGA", "Kaduna")
        )
    }
}
