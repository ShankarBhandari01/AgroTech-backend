package com.farmerxential.agri.modules.dashboard.dto.response

data class ReportExport(
    val reportType: String,
    val generatedAt: String,
    val summary: ReportSummary,
    val interventions: List<InterventionItem>,
    val extensionWorkers: List<ExtensionWorkerReportItem>
)
