package com.farmerxential.agri.modules.dashboard.dto.response

/**
 * One row of the intervention log, with the names already resolved.
 *
 * `regionName`, `scheduledDate`, `notes` and `outcome` were added because the reports table had
 * been rendering columns for all four since it was written — against fields this DTO never sent,
 * so they showed blank (and Scheduled fell back to a hardcoded date literal).
 *
 * `date` stays alongside `scheduledDate`: the dashboard's Current Interventions card reads it, and
 * it means something slightly different — the schedule if there is one, else when the row was
 * created, so a card always has something to show.
 */
data class InterventionItem(
    val id: String,
    val title: String,
    val assignedTo: String,
    val interventionType: String,
    val status: String,
    val date: String,
    val regionName: String?,
    val scheduledDate: String?,
    val notes: String?,
    val outcome: String?
)
