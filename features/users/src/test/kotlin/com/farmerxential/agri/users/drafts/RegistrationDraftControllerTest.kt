package com.farmerxential.agri.users.drafts

import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.core.security.CurrentUser
import com.farmerxential.agri.modules.users.drafts.controller.RegistrationDraftApi
import com.farmerxential.agri.modules.users.drafts.controller.impl.RegistrationDraftController
import com.farmerxential.agri.modules.users.drafts.domain.model.RegistrationDraft
import com.farmerxential.agri.modules.users.drafts.domain.model.RegistrationDraftSummary
import com.farmerxential.agri.modules.users.drafts.domain.usecase.RegistrationDraftService
import com.farmerxential.agri.modules.users.drafts.dto.request.SaveRegistrationDraftRequest
import com.fasterxml.jackson.databind.ObjectMapper
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.server.ResponseStatusException
import java.time.OffsetDateTime
import java.util.UUID

class RegistrationDraftControllerTest {

    private val service: RegistrationDraftService = mockk()
    private val controller = RegistrationDraftController(service)
    private val objectMapper = ObjectMapper()

    private val caller = CurrentUser(
        userId = UUID.randomUUID(),
        tenantId = "acme",
        email = "staff@acme.test",
        roles = setOf("EXTENSION_WORKER"),
        sessionId = null
    )
    private val draftId = UUID.randomUUID()

    private fun draft(payload: String = """{"firstName":"Musa"}""") = RegistrationDraft(
        id = draftId, tenantId = UUID.randomUUID(), createdBy = caller.userId,
        payload = payload, currentStep = 2, version = 3,
        updatedAt = OffsetDateTime.now(), expiresAt = OffsetDateTime.now().plusDays(30)
    )

    @Test
    fun `get returns the payload verbatim`() = runTest {
        coEvery { service.get("acme", caller.userId, draftId) } returns draft()

        val response = controller.get(caller, draftId)

        assertEquals("""{"firstName":"Musa"}""", response.data?.payload)
        assertEquals(3, response.data?.version)
        assertEquals(2, response.data?.currentStep)
    }

    @Test
    fun `another user's draft surfaces as not found, not forbidden`() = runTest {
        coEvery { service.get("acme", caller.userId, draftId) } throws
            ResponseStatusException(HttpStatus.NOT_FOUND, "Draft not found")

        val thrown = assertThrows<ResponseStatusException> { controller.get(caller, draftId) }

        assertEquals(HttpStatus.NOT_FOUND, thrown.statusCode)
    }

    @Test
    fun `save passes the caller's own id and version through, never the body's idea of them`() = runTest {
        val request = SaveRegistrationDraftRequest(
            payload = objectMapper.readTree("""{"firstName":"Musa"}"""),
            currentStep = 4,
            version = 7
        )
        coEvery { service.save(any(), any(), any(), any(), any(), any()) } returns draft()

        controller.save(caller, draftId, request)

        coVerify(exactly = 1) {
            service.save("acme", caller.userId, draftId, """{"firstName":"Musa"}""", 4, 7)
        }
    }

    @Test
    fun `the list carries the label the service derived`() = runTest {
        coEvery { service.list("acme", caller.userId) } returns listOf(
            RegistrationDraftSummary(
                id = draftId, label = "Musa Bello", currentStep = 1,
                updatedAt = OffsetDateTime.now(), expiresAt = OffsetDateTime.now().plusDays(30)
            )
        )

        val response = controller.list(caller)

        assertEquals(listOf("Musa Bello"), response.data?.map { it.label })
    }

    /**
     * A draft holds a NIN, a phone number and an address that nobody has verified yet. An endpoint
     * added here later without a @PreAuthorize would serve all of it to any authenticated user in
     * the tenant, and nothing else in the build would notice.
     */
    @Test
    fun `every endpoint on the API is authorization-gated`() {
        val ungated = RegistrationDraftApi::class.java.declaredMethods
            .filter { it.isAnnotationPresent(PreAuthorize::class.java).not() }
            .map { it.name }

        assertTrue(ungated.isEmpty()) { "Draft endpoints without @PreAuthorize: $ungated" }
        assertTrue(
            RegistrationDraftApi::class.java.declaredMethods.all {
                it.getAnnotation(PreAuthorize::class.java).value == Authz.FARMERS_CREATE
            }
        ) { "Draft endpoints must be gated on FARMERS_CREATE — drafting a farmer is creating one" }
    }
}
