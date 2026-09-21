package com.farmerxential.agri.interventions

import com.farmerxential.agri.modules.interventions.domain.model.InterventionStatus
import com.farmerxential.agri.modules.interventions.domain.model.InterventionStatus.CANCELLED
import com.farmerxential.agri.modules.interventions.domain.model.InterventionStatus.COMPLETED
import com.farmerxential.agri.modules.interventions.domain.model.InterventionStatus.IN_PROGRESS
import com.farmerxential.agri.modules.interventions.domain.model.InterventionStatus.PENDING
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class InterventionStatusTest {

    /**
     * The whole table, both directions, rather than a few happy paths. Sixteen pairs is small
     * enough to write down, and writing them down is what stops "completed -> pending" from
     * quietly becoming legal the next time someone edits [InterventionStatus.canTransitionTo].
     */
    private val allowed = setOf(
        PENDING to PENDING,
        PENDING to IN_PROGRESS,
        PENDING to CANCELLED,
        IN_PROGRESS to IN_PROGRESS,
        IN_PROGRESS to COMPLETED,
        IN_PROGRESS to CANCELLED,
        COMPLETED to COMPLETED,
        CANCELLED to CANCELLED
    )

    @Test
    fun `every transition is allowed or refused exactly as the table says`() {
        for (from in InterventionStatus.entries) {
            for (to in InterventionStatus.entries) {
                assertEquals(
                    (from to to) in allowed,
                    from.canTransitionTo(to),
                    "$from -> $to"
                )
            }
        }
    }

    @Test
    fun `a terminal status goes nowhere else`() {
        assertTrue(COMPLETED.isTerminal)
        assertTrue(CANCELLED.isTerminal)
        assertFalse(PENDING.isTerminal)
        assertFalse(IN_PROGRESS.isTerminal)

        assertFalse(COMPLETED.canTransitionTo(PENDING))
        assertFalse(COMPLETED.canTransitionTo(IN_PROGRESS))
        assertFalse(COMPLETED.canTransitionTo(CANCELLED))
        assertFalse(CANCELLED.canTransitionTo(IN_PROGRESS))
    }

    @Test
    fun `pending cannot jump straight to completed`() {
        assertFalse(PENDING.canTransitionTo(COMPLETED))
    }

    @Test
    fun `the wire form is what the column and the frontend already use`() {
        assertEquals("in_progress", IN_PROGRESS.wire)
        assertEquals(IN_PROGRESS, InterventionStatus.fromWire("in_progress"))
        assertEquals(IN_PROGRESS, InterventionStatus.fromWire("  IN_PROGRESS  "))
        assertNull(InterventionStatus.fromWire("done"))
        assertNull(InterventionStatus.fromWire(null))
    }
}
