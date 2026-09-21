package com.farmerxential.agri.modules.dashboard.dto.response

data class AlertTrendWeek(val week: String, val critical: Int, val high: Int, val medium: Int, val low: Int)
