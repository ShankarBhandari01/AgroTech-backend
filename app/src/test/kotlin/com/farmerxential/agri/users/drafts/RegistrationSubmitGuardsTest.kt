package com.farmerxential.agri.users.drafts

import com.farmerxential.agri.modules.users.domain.usecase.REGISTRATION_ENDPOINT
import com.farmerxential.agri.modules.users.domain.usecase.claimRegistration
import com.farmerxential.agri.modules.users.domain.usecase.spendDraft
import com.farmerxential.agri.modules.users.drafts.domain.port.RegistrationDraftRepositoryPort
import com.farmerxential.agri.modules.users.idempotency.domain.model.IdempotencyRecord
import com.farmerxential.agri.modules.users.idempotency.domain.port.IdempotencyKeyRepositoryPort
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

/**
 * Registration is trivially duplicable — an impatient double-click, or a client retrying a request
 * that actually succeeded. Two guards, covering different failures, asserted here because both are
 * invisible until the day there are two farmers where there should be one.
 */
class RegistrationSubmitGuardsTest {

    private val drafts: RegistrationDraftRepositoryPort = mockk()
    private val keys: IdempotencyKeyRepositoryPort = mockk()

    private val tenant = UUID.randomUUID()
    private val owner = UUID.randomUUID()
    private val draftId = UUID.randomUUID()

    // ---------------------------------------------------------------- draft-spend

    @Test
    fun `a draft that is already gone stops the second submit`() = runTest {
        coEvery { drafts.deleteOwned(draftId, tenant, owner) } returns false

        val thrown = assertThrows<ResponseStatusException> {
            spendDraft(drafts, draftId, tenant, owner)
        }

        assertEquals(HttpStatus.CONFLICT, thrown.statusCode)
    }

    @Test
    fun `a live draft is spent exactly once`() = runTest {
        coEvery { drafts.deleteOwned(draftId, tenant, owner) } returns true

        spendDraft(drafts, draftId, tenant, owner)

        coVerify(exactly = 1) { drafts.deleteOwned(draftId, tenant, owner) }
    }

    // ---------------------------------------------------------------- idempotency

    @Test
    fun `an unused key is claimed and the registration proceeds`() = runTest {
        coEvery { keys.claim(tenant, REGISTRATION_ENDPOINT, "k", owner, "hash") } returns null

        assertNull(claimRegistration(keys, tenant, owner, "k", "hash"))
    }

    @Test
    fun `a replay returns the farmer the first attempt created`() = runTest {
        val created = UUID.randomUUID()
        coEvery { keys.claim(tenant, REGISTRATION_ENDPOINT, "k", owner, "hash") } returns
            IdempotencyRecord(requestHash = "hash", resultUserId = created)

        assertEquals(created, claimRegistration(keys, tenant, owner, "k", "hash"))
    }

    @Test
    fun `a retry while the first attempt is still running is refused`() = runTest {
        coEvery { keys.claim(tenant, REGISTRATION_ENDPOINT, "k", owner, "hash") } returns
            IdempotencyRecord(requestHash = "hash", resultUserId = null)

        val thrown = assertThrows<ResponseStatusException> {
            claimRegistration(keys, tenant, owner, "k", "hash")
        }

        assertEquals(HttpStatus.CONFLICT, thrown.statusCode)
    }

    /**
     * The client bug this exists for: a key that was not rotated between two different farmers.
     * Without the hash the second registration silently returns the first farmer, and whoever was
     * being registered second never exists.
     */
    @Test
    fun `the same key carrying a different request is rejected, not replayed`() = runTest {
        coEvery { keys.claim(tenant, REGISTRATION_ENDPOINT, "k", owner, "hash-b") } returns
            IdempotencyRecord(requestHash = "hash-a", resultUserId = UUID.randomUUID())

        val thrown = assertThrows<ResponseStatusException> {
            claimRegistration(keys, tenant, owner, "k", "hash-b")
        }

        assertEquals(HttpStatus.CONFLICT, thrown.statusCode)
    }
}
