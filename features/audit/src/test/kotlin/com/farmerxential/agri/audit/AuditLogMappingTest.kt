package com.farmerxential.agri.audit

import com.farmerxential.agri.modules.audit.data.entity.UserActivityLogEntity
import com.farmerxential.agri.modules.audit.data.repository.AuditLogR2dbcRepository
import com.farmerxential.agri.modules.audit.data.repository.AuditLogRepositoryAdapter
import com.farmerxential.agri.modules.audit.domain.model.UserActivityLog
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.util.UUID

/**
 * Task 1 of the activity-audit-capture plan: the new enrichment fields must survive a
 * domain -> entity -> domain round trip through [AuditLogRepositoryAdapter], the same way
 * `details` already does. These assert the real mapping functions (via `save`, capturing what
 * is handed to the R2DBC repository), not a mock of the adapter itself.
 */
class AuditLogMappingTest {

    private val repository: AuditLogR2dbcRepository = mockk()
    private val adapter = AuditLogRepositoryAdapter(repository)

    @Test
    fun `save round trips every new field including changes as jsonb`() = runTest {
        val entitySlot = slot<UserActivityLogEntity>()
        coEvery { repository.save(capture(entitySlot)) } answers { entitySlot.captured }

        val log = UserActivityLog(
            userId = UUID.randomUUID(),
            tenantId = UUID.randomUUID(),
            action = "PATCH",
            resource = "farmers/123",
            userAgent = "Mozilla/5.0",
            actionType = "APPROVE",
            entityType = "farmer",
            entityLabel = "Musa Ibrahim",
            changes = """{"status":{"from":"PENDING","to":"APPROVED"}}""",
            deviceType = "desktop",
            osName = "macOS",
            browserName = "Chrome"
        )

        val saved = adapter.save(log)

        // What actually reached the data layer: changes is a real jsonb Json wrapper, not a string column.
        assertEquals("""{"status":{"from":"PENDING","to":"APPROVED"}}""", entitySlot.captured.changes?.asString())

        // What the domain gets back after mapping the entity home.
        assertEquals("APPROVE", saved.actionType)
        assertEquals("farmer", saved.entityType)
        assertEquals("Musa Ibrahim", saved.entityLabel)
        assertEquals("""{"status":{"from":"PENDING","to":"APPROVED"}}""", saved.changes)
        assertEquals("desktop", saved.deviceType)
        assertEquals("macOS", saved.osName)
        assertEquals("Chrome", saved.browserName)
        assertEquals("Mozilla/5.0", saved.userAgent)
    }

    @Test
    fun `null enrichment fields stay null through the round trip`() = runTest {
        val entitySlot = slot<UserActivityLogEntity>()
        coEvery { repository.save(capture(entitySlot)) } answers { entitySlot.captured }

        val log = UserActivityLog(action = "POST", resource = "farmers")

        val saved = adapter.save(log)

        assertNull(entitySlot.captured.changes)
        assertNull(saved.actionType)
        assertNull(saved.entityType)
        assertNull(saved.entityLabel)
        assertNull(saved.changes)
        assertNull(saved.deviceType)
        assertNull(saved.osName)
        assertNull(saved.browserName)
        assertNull(saved.userAgent)
    }
}
