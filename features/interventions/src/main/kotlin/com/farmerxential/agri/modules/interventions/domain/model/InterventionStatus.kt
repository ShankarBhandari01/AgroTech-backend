package com.farmerxential.agri.modules.interventions.domain.model

import com.fasterxml.jackson.annotation.JsonCreator
import com.fasterxml.jackson.annotation.JsonValue

/**
 * Where an intervention has got to, and where it is allowed to go next.
 *
 * The transition rules are here rather than in the service because they are the only thing that
 * makes the reports screen's "completed vs in progress" counts mean anything. Without them a row
 * can go from completed back to pending and the same six numbers describe two different weeks.
 *
 * The wire form is snake_case because that is what is already in the column and already on the
 * frontend; [wire] is what Jackson reads and writes, so the Kotlin name never leaks into JSON.
 */
enum class InterventionStatus(@get:JsonValue val wire: String) {
    PENDING("pending"),
    IN_PROGRESS("in_progress"),
    COMPLETED("completed"),
    CANCELLED("cancelled");

    /** Done is done. A terminal status is the end of the row's story, and reopening it would be a new intervention. */
    val isTerminal: Boolean get() = this == COMPLETED || this == CANCELLED

    fun canTransitionTo(next: InterventionStatus): Boolean = when {
        // Re-sending the status a row already has is idempotent, not illegal — a double-tapped
        // button and a retried request are the same thing to the server.
        next == this -> true
        isTerminal -> false
        next == CANCELLED -> true
        this == PENDING -> next == IN_PROGRESS
        this == IN_PROGRESS -> next == COMPLETED
        else -> false
    }

    companion object {
        @JvmStatic
        @JsonCreator
        fun fromWire(value: String?): InterventionStatus? =
            value?.trim()?.lowercase()?.let { v -> entries.firstOrNull { it.wire == v } }
    }
}
