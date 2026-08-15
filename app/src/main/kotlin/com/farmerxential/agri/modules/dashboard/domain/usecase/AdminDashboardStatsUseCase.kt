package com.farmerxential.agri.modules.dashboard.domain.usecase

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.alerts.domain.model.Alert
import com.farmerxential.agri.modules.alerts.domain.port.AlertRepositoryPort
import com.farmerxential.agri.modules.dashboard.dto.response.AlertTrendDatum
import com.farmerxential.agri.modules.dashboard.dto.response.DashboardStats
import com.farmerxential.agri.modules.dashboard.dto.response.InterventionTypeDatum
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerRepositoryPort
import com.farmerxential.agri.modules.interventions.domain.model.Intervention
import com.farmerxential.agri.modules.interventions.domain.port.InterventionRepositoryPort
import com.farmerxential.agri.modules.machinelearning.domain.port.FarmerPredictionRepositoryPort
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Component
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

@Component
class AdminDashboardStatsUseCase(
    private val farmerRepository: FarmerRepositoryPort,
    private val predictionRepository: FarmerPredictionRepositoryPort,
    private val alertRepository: AlertRepositoryPort,
    private val interventionRepository: InterventionRepositoryPort,
    private val tenantResolver: TenantResolver
) {
    suspend fun execute(tenantId: String): DashboardStats {
        val tenantUuid = tenantResolver.resolve(tenantId) ?: return DashboardStats()

        val totalFarmers = farmerRepository.countByTenantId(tenantUuid)
        val highRiskFarmersCount = farmerRepository.countHighRiskByTenant(tenantUuid, HIGH_RISK_VULNERABILITY_THRESHOLD)
        // No dedicated NDVI store yet; average prediction confidence is the closest real proxy.
        val averageConfidence = predictionRepository.averageConfidenceByTenant(tenantUuid) ?: DEFAULT_AVERAGE_NDVI

        val alerts = alertRepository.findAllForTenant(tenantUuid).toList()
        val interventions = interventionRepository.findAllForTenant(tenantUuid).toList()

        return DashboardStats(
            totalFarmers = totalFarmers,
            // Real count from the alerts table (was a hardcoded demo 18 before the alerts feature).
            activeAlerts = alerts.count { it.status == "active" || it.status == "acknowledged" },
            highRiskFarmersCount = highRiskFarmersCount.toInt(),
            averageNdvi = averageConfidence,
            interventionTypeData = buildInterventionMix(interventions),
            alertTrendData = buildAlertTrend(alerts)
        )
    }

    /** Share of each intervention category — feeds the "Intervention Mix" donut. */
    private fun buildInterventionMix(interventions: List<Intervention>): List<InterventionTypeDatum> {
        if (interventions.isEmpty()) return emptyList()
        val total = interventions.size
        return interventions
            .groupingBy { it.type.ifBlank { "other" } }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .mapIndexed { index, (type, count) ->
                InterventionTypeDatum(
                    name = prettify(type),
                    value = (count * 100.0 / total).roundToInt(),
                    color = PALETTE[index % PALETTE.size]
                )
            }
    }

    /** Last [TREND_WEEKS] weekly buckets of alerts by severity — feeds the incident-trend chart. */
    private fun buildAlertTrend(alerts: List<Alert>): List<AlertTrendDatum> {
        val today = LocalDate.now()
        val criticals = IntArray(TREND_WEEKS)
        val highs = IntArray(TREND_WEEKS)
        val mediums = IntArray(TREND_WEEKS)
        val lows = IntArray(TREND_WEEKS)

        for (a in alerts) {
            val weeksAgo = ChronoUnit.WEEKS.between(a.issuedAt.toLocalDate(), today).toInt()
            if (weeksAgo < 0 || weeksAgo >= TREND_WEEKS) continue
            val idx = TREND_WEEKS - 1 - weeksAgo // oldest bucket first, current week last
            when (a.level.lowercase()) {
                "critical" -> criticals[idx]++
                "high" -> highs[idx]++
                "medium" -> mediums[idx]++
                else -> lows[idx]++
            }
        }

        return (0 until TREND_WEEKS).map { i ->
            val weekStart = today.minusWeeks((TREND_WEEKS - 1 - i).toLong())
            AlertTrendDatum(
                date = weekStart.format(WEEK_LABEL),
                critical = criticals[i],
                high = highs[i],
                medium = mediums[i],
                low = lows[i]
            )
        }
    }

    private fun prettify(raw: String): String =
        raw.replace('_', ' ').replaceFirstChar { it.uppercase() }

    companion object {
        private const val HIGH_RISK_VULNERABILITY_THRESHOLD = 0.7
        private const val DEFAULT_AVERAGE_NDVI = 0.68
        private const val TREND_WEEKS = 6
        private val WEEK_LABEL = DateTimeFormatter.ofPattern("MMM d")
        // Donut slice colours (hex) — matches the app's teal/emerald/sky/amber/indigo/rose palette.
        private val PALETTE = listOf(
            "#14B8A6", "#10B981", "#0EA5E9", "#F59E0B", "#6366F1", "#F43F5E", "#8B5CF6", "#84CC16"
        )
    }
}
