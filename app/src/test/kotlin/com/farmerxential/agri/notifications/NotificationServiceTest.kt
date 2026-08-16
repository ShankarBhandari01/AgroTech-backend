package com.farmerxential.agri.notifications

import com.farmerxential.agri.contracts.notification.InboxEntry
import com.farmerxential.agri.contracts.notification.InboxSeverity
import com.farmerxential.agri.modules.notifications.domain.model.Notification
import com.farmerxential.agri.modules.notifications.domain.port.NotificationRepositoryPort
import com.farmerxential.agri.modules.notifications.domain.usecase.NotificationInboxWriterAdapter
import com.farmerxential.agri.modules.notifications.domain.usecase.impl.NotificationServiceImpl
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

class NotificationServiceTest {

    private lateinit var repository: NotificationRepositoryPort
    private lateinit var service: NotificationServiceImpl
    private lateinit var writer: NotificationInboxWriterAdapter

    private val userId = UUID.randomUUID()
    private val tenantId = UUID.randomUUID()
    private val notificationId = UUID.randomUUID()

    @BeforeEach
    fun setUp() {
        repository = mockk()
        service = NotificationServiceImpl(repository)
        writer = NotificationInboxWriterAdapter(repository)
    }

    private fun row() = Notification(
        id = notificationId, tenantId = tenantId, userId = userId,
        eventType = "FarmerPendingReview", severity = InboxSeverity.WARNING,
        title = "Farmer pending review", body = "Ada was registered", dedupeKey = "k1"
    )

    @Test
    fun `list clamps the page size and turns page into an offset`() = runTest {
        every { repository.findPage(userId, false, 100, 200) } returns flowOf(row())
        coEvery { repository.count(userId, false) } returns 1

        val result = service.list(userId, unreadOnly = false, page = 3, limit = 5000)

        assertEquals(100, result.limit)
        assertEquals(3, result.page)
        assertEquals(1, result.total)
    }

    @Test
    fun `marking another user's notification is a 404, not a silent no-op`() = runTest {
        coEvery { repository.markRead(notificationId, userId) } returns null

        val error = assertThrows<ResponseStatusException> { service.markRead(userId, notificationId) }

        assertEquals(HttpStatus.NOT_FOUND, error.statusCode)
    }

    @Test
    fun `dismissing a notification that is not yours is a 404`() = runTest {
        coEvery { repository.delete(notificationId, userId) } returns false

        val error = assertThrows<ResponseStatusException> { service.dismiss(userId, notificationId) }

        assertEquals(HttpStatus.NOT_FOUND, error.statusCode)
    }

    @Test
    fun `the writer inserts one row per entry and reports how many landed`() = runTest {
        val entries = listOf(entry("a"), entry("b"), entry("c"))
        val captured = mutableListOf<Notification>()
        coEvery { repository.insertIfAbsent(capture(captured)) } returnsMany listOf(true, true, false)

        val written = writer.write(entries)

        // The third was a duplicate the unique constraint rejected — success, not failure.
        assertEquals(2, written)
        assertEquals(3, captured.size)
        assertTrue(captured.all { it.tenantId == tenantId })
    }

    @Test
    fun `the writer tolerates an empty batch without touching the repository`() = runTest {
        assertEquals(0, writer.write(emptyList()))
        coVerify(exactly = 0) { repository.insertIfAbsent(any()) }
    }

    private fun entry(key: String) = InboxEntry(
        tenantId = tenantId, userId = UUID.randomUUID(), eventType = "FarmerPendingReview",
        severity = InboxSeverity.WARNING, title = "t", body = "b", dedupeKey = key
    )
}
