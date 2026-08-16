package com.farmerxential.agri.contracts.notification

import com.fasterxml.jackson.annotation.JsonCreator
import com.fasterxml.jackson.annotation.JsonValue

/**
 * How loud a notification is. Drives the bell menu's icon and colour.
 *
 * [wire] is what goes in the column and on the wire, so the Kotlin name never leaks into JSON or
 * SQL — the CHECK constraint in V39 lists the lowercase forms.
 */
enum class InboxSeverity(@get:JsonValue val wire: String) {
    INFO("info"),
    SUCCESS("success"),
    WARNING("warning"),
    CRITICAL("critical");

    companion object {
        @JvmStatic
        @JsonCreator
        fun fromWire(value: String?): InboxSeverity? =
            value?.trim()?.lowercase()?.let { v -> entries.firstOrNull { it.wire == v } }
    }
}
