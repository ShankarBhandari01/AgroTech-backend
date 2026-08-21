package com.farmerxential.agri.users.drafts

import com.farmerxential.agri.modules.users.drafts.data.entity.RegistrationDraftEntity
import com.farmerxential.agri.modules.users.drafts.data.repository.RegistrationDraftR2dbcRepository
import com.farmerxential.agri.modules.users.drafts.data.repository.RegistrationDraftRepositoryAdapter
import io.mockk.coEvery
import io.mockk.mockk
import io.r2dbc.postgresql.codec.Json
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.OffsetDateTime
import java.util.UUID

class RegistrationDraftRepositoryAdapterTest {

    private val repository: RegistrationDraftR2dbcRepository = mockk(relaxed = true)
    private val adapter = RegistrationDraftRepositoryAdapter(repository)

    private val tenant = UUID.randomUUID()
    private val owner = UUID.randomUUID()
    private val draftId = UUID.randomUUID()

    private fun entity() = RegistrationDraftEntity(
        id = draftId,
        tenantId = tenant,
        createdBy = owner,
        payload = Json.of("""{"firstName":"Musa"}"""),
        currentStep = 2,
        version = 3,
        createdAt = OffsetDateTime.now(),
        updatedAt = OffsetDateTime.now(),
        expiresAt = OffsetDateTime.now().plusDays(30)
    )

    @Test
    fun `the jsonb payload arrives as a plain string`() = runTest {
        coEvery { repository.findOwned(draftId, tenant, owner) } returns entity()

        val draft = adapter.findOwned(draftId, tenant, owner)

        assertEquals("""{"firstName":"Musa"}""", draft?.payload)
        assertEquals(3, draft?.version)
        assertEquals(2, draft?.currentStep)
    }

    @Test
    fun `someone else's draft is simply absent`() = runTest {
        coEvery { repository.findOwned(draftId, tenant, owner) } returns null

        assertNull(adapter.findOwned(draftId, tenant, owner))
    }

    @Test
    fun `a stale version updates nothing and reports it`() = runTest {
        coEvery { repository.updateIfVersionMatches(any(), any(), any(), any(), any(), any()) } returns 0L

        val updated = adapter.update(
            id = draftId, tenantId = tenant, createdBy = owner,
            payload = "{}", currentStep = 1, expectedVersion = 7
        )

        assertNull(updated)
    }
}
