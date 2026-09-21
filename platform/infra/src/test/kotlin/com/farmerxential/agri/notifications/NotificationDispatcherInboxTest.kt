package com.farmerxential.agri.notifications

import com.farmerxential.agri.contracts.identity.UserBrief
import com.farmerxential.agri.contracts.identity.UserDirectory
import com.farmerxential.agri.contracts.notification.InboxEntry
import com.farmerxential.agri.contracts.notification.NotificationInboxWriter
import com.farmerxential.agri.core.notifications.FarmerPendingReview
import com.farmerxential.agri.infra.notifications.NotificationDispatcherImpl
import com.farmerxential.agri.core.notifications.UserInvited
import com.farmerxential.agri.infra.notifications.outbox.NotificationOutboxR2dbcRepository
import com.farmerxential.agri.infra.notifications.outbox.OutboxStatus
import com.fasterxml.jackson.databind.ObjectMapper
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

/**
 * NotificationDispatcher's constructor is (users, tenants, templates, repository, outboxService,
 * objectMapper, inbox). Only the inbox behaviour is asserted here; the outbox path has its own
 * coverage elsewhere.
 */
class NotificationDispatcherInboxTest {

    private val tenantId = UUID.randomUUID()
    private val farmerId = UUID.randomUUID()

    private fun brief(name: String) = UserBrief(
        id = UUID.randomUUID(), firstName = name, lastName = "X",
        email = "$name@example.test", phone = null
    )

    @Test
    fun `an audience of three produces three inbox entries from one event`() = runTest {
        val users: UserDirectory = mockk()
        val inbox: NotificationInboxWriter = mockk()
        val event = FarmerPendingReview(tenantId = tenantId, farmerId = farmerId, farmerName = "Ada Obi")

        coEvery { users.findByRolesInTenant(tenantId, event.audienceRoles) } returns
            listOf(brief("a"), brief("b"), brief("c"))
        val written = slot<List<InboxEntry>>()
        coEvery { inbox.write(capture(written)) } returns 3

        val dispatcher = NotificationDispatcherImpl(
            users = users,
            tenants = mockk(relaxed = true),
            templates = mockk(relaxed = true),
            repository = mockk(relaxed = true),
            outboxService = mockk(relaxed = true),
            objectMapper = ObjectMapper(),
            inbox = inbox,
            realtime = mockk(relaxed = true)
        )

        dispatcher.dispatch(event)

        assertEquals(3, written.captured.size)
        assertTrue(written.captured.all { it.tenantId == tenantId })
        assertTrue(written.captured.all { it.dedupeKey == event.dedupeKey })
        // Every entry addresses a different person.
        assertEquals(3, written.captured.map { it.userId }.distinct().size)
    }

    @Test
    fun `an event that does not write to the inbox never calls the writer`() = runTest {
        val users: UserDirectory = mockk(relaxed = true)
        val inbox: NotificationInboxWriter = mockk()   // NOT relaxed: any call fails the test
        val dispatcher = NotificationDispatcherImpl(
            users = users,
            tenants = mockk(relaxed = true),
            templates = mockk(relaxed = true),
            repository = mockk(relaxed = true),
            outboxService = mockk(relaxed = true),
            objectMapper = ObjectMapper(),
            inbox = inbox,
            realtime = mockk(relaxed = true)
        )

        dispatcher.dispatch(
            UserInvited(
                tenantId = tenantId, userId = UUID.randomUUID(), firstName = "Ada",
                activationToken = "tok", expiresAt = Instant.now().plusSeconds(3600),
                organizationName = "Acme"
            )
        )

        coVerify(exactly = 0) { inbox.write(any()) }
    }

    @Test
    fun `an inbox-only event with no reachable channel does not write a FAILED outbox row`() = runTest {
        val users: UserDirectory = mockk()
        val inbox: NotificationInboxWriter = mockk()
        val repository: NotificationOutboxR2dbcRepository = mockk(relaxed = true)
        val event = FarmerPendingReview(tenantId = tenantId, farmerId = farmerId, farmerName = "Ada Obi")

        coEvery { users.findByRolesInTenant(tenantId, event.audienceRoles) } returns emptyList()

        val dispatcher = NotificationDispatcherImpl(
            users = users,
            tenants = mockk(relaxed = true),
            templates = mockk(relaxed = true),
            repository = repository,
            outboxService = mockk(relaxed = true),
            objectMapper = ObjectMapper(),
            inbox = inbox,
            realtime = mockk(relaxed = true)
        )

        dispatcher.dispatch(event)

        // Nothing "failed" here — an inbox-only event with no channels is success by design, not a
        // dead letter. No outbox row of any kind, let alone a FAILED one, may be written.
        coVerify(exactly = 0) {
            repository.insertIfAbsent(
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()
            )
        }
    }

    @Test
    fun `a non-inbox event with no reachable channel still writes a FAILED outbox row`() = runTest {
        val users: UserDirectory = mockk(relaxed = true) // findById -> null, so no email or phone
        val inbox: NotificationInboxWriter = mockk() // NOT relaxed: UserInvited never writes to inbox
        val repository: NotificationOutboxR2dbcRepository = mockk(relaxed = true)
        val status = slot<String>()

        coEvery {
            repository.insertIfAbsent(
                id = any(), tenantId = any(), userId = any(), eventType = any(), channel = any(),
                destination = any(), subject = any(), fromName = any(), replyTo = any(), body = any(),
                payload = any(), status = capture(status), lastError = any(), dedupeKey = any()
            )
        } returns 1L

        val dispatcher = NotificationDispatcherImpl(
            users = users,
            tenants = mockk(relaxed = true),
            templates = mockk(relaxed = true),
            repository = repository,
            outboxService = mockk(relaxed = true),
            objectMapper = ObjectMapper(),
            inbox = inbox,
            realtime = mockk(relaxed = true)
        )

        dispatcher.dispatch(
            UserInvited(
                tenantId = tenantId, userId = UUID.randomUUID(), firstName = "Ada",
                activationToken = "tok", expiresAt = Instant.now().plusSeconds(3600),
                organizationName = "Acme"
            )
        )

        assertEquals(OutboxStatus.FAILED, status.captured)
    }
}
