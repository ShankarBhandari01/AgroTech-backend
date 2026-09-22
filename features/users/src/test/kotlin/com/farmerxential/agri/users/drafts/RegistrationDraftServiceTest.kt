package com.farmerxential.agri.users.drafts

import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.contracts.media.MediaAttachments
import com.farmerxential.agri.modules.users.drafts.domain.model.RegistrationDraft
import com.farmerxential.agri.modules.users.drafts.domain.port.RegistrationDraftRepositoryPort
import com.farmerxential.agri.modules.users.drafts.domain.usecase.impl.RegistrationDraftServiceImpl
import com.fasterxml.jackson.databind.ObjectMapper
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException
import java.time.OffsetDateTime
import java.util.UUID

/**
 * The decisions worth asserting: that a stale save is refused rather than applied, that a photo a
 * draft references is held back from the sweep, and that a draft's label survives an empty form.
 */
class RegistrationDraftServiceTest {

    private val repository: RegistrationDraftRepositoryPort = mockk(relaxed = true)
    private val mediaAttachments: MediaAttachments = mockk(relaxed = true)
    private val tenantResolver: TenantResolver = mockk()
    private val service = RegistrationDraftServiceImpl(repository, mediaAttachments, tenantResolver, ObjectMapper())

    private val tenantHeader = "acme"
    private val tenant = UUID.randomUUID()
    private val owner = UUID.randomUUID()
    private val draftId = UUID.randomUUID()

    init {
        coEvery { tenantResolver.resolve(tenantHeader) } returns tenant
    }

    private fun draft(payload: String, version: Int = 1) = RegistrationDraft(
        id = draftId, tenantId = tenant, createdBy = owner, payload = payload,
        currentStep = 0, version = version,
        updatedAt = OffsetDateTime.now(), expiresAt = OffsetDateTime.now().plusDays(30)
    )

    @Test
    fun `a stale version is a conflict, not a silent overwrite`() = runTest {
        coEvery { repository.update(any(), any(), any(), any(), any(), 1) } returns null
        coEvery { repository.findOwned(draftId, tenant, owner) } returns draft("{}", version = 4)

        val thrown = assertThrows<ResponseStatusException> {
            service.save(tenantHeader, owner, draftId, "{}", currentStep = 0, expectedVersion = 1)
        }

        assertEquals(HttpStatus.CONFLICT, thrown.statusCode)
    }

    @Test
    fun `a stale version on a draft that is simply gone is a 404`() = runTest {
        coEvery { repository.update(any(), any(), any(), any(), any(), 1) } returns null
        coEvery { repository.findOwned(draftId, tenant, owner) } returns null

        val thrown = assertThrows<ResponseStatusException> {
            service.save(tenantHeader, owner, draftId, "{}", currentStep = 0, expectedVersion = 1)
        }

        assertEquals(HttpStatus.NOT_FOUND, thrown.statusCode)
    }

    @Test
    fun `every photo the draft references is held back from the staging sweep`() = runTest {
        val payload = """
            {"profilePicture":"pp.jpg",
             "userProfile":{"farms":[{"farmPhoto":"one.jpg"},{"farmPhoto":"two.jpg"},{}]}}
        """.trimIndent()
        val saved = draft(payload, version = 2)
        coEvery { repository.update(any(), any(), any(), any(), any(), 1) } returns saved

        service.save(tenantHeader, owner, draftId, payload, currentStep = 1, expectedVersion = 1)

        coVerify(exactly = 1) {
            mediaAttachments.retain(setOf("pp.jpg", "one.jpg", "two.jpg"), saved.expiresAt)
        }
    }

    /**
     * The shape a real draft actually has — the composer's own state, which is NOT the submit shape.
     * Fixed paths (`profilePicture`, `userProfile.farms[].farmPhoto`) found nothing here, retained
     * nothing, and the photos were swept 24 hours later with no error anywhere.
     */
    @Test
    fun `photos are found in the shape the form keeps mid-edit, not just the submit shape`() = runTest {
        val payload = """
            {"person":{"firstName":"Musa","profilePicture":"pp.jpg"},
             "farmer":{"farms":[{"farmPhoto":"one.jpg"},{"farmPhoto":""},{"farmPhoto":"two.jpg"}]},
             "office":{}}
        """.trimIndent()
        val saved = draft(payload, version = 2)
        coEvery { repository.update(any(), any(), any(), any(), any(), 1) } returns saved

        service.save(tenantHeader, owner, draftId, payload, currentStep = 2, expectedVersion = 1)

        coVerify(exactly = 1) {
            mediaAttachments.retain(setOf("pp.jpg", "one.jpg", "two.jpg"), saved.expiresAt)
        }
    }

    @Test
    fun `an oversized payload is refused before it reaches the database`() = runTest {
        val huge = "{\"a\":\"" + "x".repeat(300 * 1024) + "\"}"

        val thrown = assertThrows<ResponseStatusException> {
            service.save(tenantHeader, owner, draftId, huge, currentStep = 0, expectedVersion = 1)
        }

        assertEquals(HttpStatus.PAYLOAD_TOO_LARGE, thrown.statusCode)
        coVerify(exactly = 0) { repository.update(any(), any(), any(), any(), any(), any()) }
    }

    /**
     * Labels come from the shape a draft actually has — the form's own nesting — and fall back to
     * what is being created rather than to "Untitled", which is indistinguishable three rows down.
     */
    @Test
    fun `the list label falls back from name to phone to the role being registered`() = runTest {
        coEvery { repository.listOwned(tenant, owner) } returns flowOf(
            draft("""{"person":{"firstName":"Musa","lastName":"Bello"},"roles":["FARMER"]}"""),
            draft("""{"person":{"phone":"08030000000"},"roles":["FARMER"]}"""),
            draft("""{"person":{},"roles":["FARMER"]}"""),
            draft("""{"person":{},"roles":["EXTENSION_WORKER"]}"""),
            draft("""{"person":{},"roles":["OFFICE_USER"]}"""),
            draft("{}")
        )

        val labels = service.list(tenantHeader, owner).map { it.label }

        assertEquals(
            listOf("Musa Bello", "08030000000", "New farmer", "New extension worker", "New office user", "New user"),
            labels,
        )
    }

    @Test
    fun `a payload that is not JSON at all still saves, and simply retains nothing`() = runTest {
        val saved = draft("not json", version = 2)
        coEvery { repository.update(any(), any(), any(), any(), any(), 1) } returns saved

        service.save(tenantHeader, owner, draftId, "not json", currentStep = 0, expectedVersion = 1)

        coVerify(exactly = 0) { mediaAttachments.retain(any(), any()) }
    }
}
