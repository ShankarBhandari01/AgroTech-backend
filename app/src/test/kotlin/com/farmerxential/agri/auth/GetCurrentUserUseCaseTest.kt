package com.farmerxential.agri.auth

import com.farmerxential.agri.modules.auth.dto.CurrentUserProjection
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.auth.domain.usecase.GetCurrentUserUseCase
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.mockk.coEvery
import io.mockk.mockk
import io.r2dbc.postgresql.codec.Json
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import com.farmerxential.agri.core.cache.TenantScopedCache
import com.farmerxential.agri.core.config.CacheProperties
import com.farmerxential.agri.testsupport.PassthroughCacheService
import java.util.UUID

class GetCurrentUserUseCaseTest {

    private lateinit var userRepository: UserRepositoryPort
    private lateinit var useCase: GetCurrentUserUseCase

    private val userId = UUID.randomUUID()

    @BeforeEach
    fun setUp() {
        userRepository = mockk()
        // A real TenantScopedCache over a passthrough delegate: with no tenant in context it calls
        // the loader directly, which is exactly the uncached behaviour these tests assert.
        useCase = GetCurrentUserUseCase(
            userRepository,
            jacksonObjectMapper(),
            TenantScopedCache(PassthroughCacheService()),
            CacheProperties(),
        )
    }

    @Test
    fun `throws when userId is not a valid UUID`() = runTest {
        assertThrows<IllegalArgumentException> {
            kotlinx.coroutines.runBlocking { useCase.execute("not-a-uuid") }
        }
    }

    @Test
    fun `throws when no profile row is returned`() = runTest {
        coEvery { userRepository.getCurrentUserProfile(userId) } returns null

        assertThrows<IllegalArgumentException> {
            kotlinx.coroutines.runBlocking { useCase.execute(userId.toString()) }
        }
    }

    @Test
    fun `deserializes tenant, roles with nested permissions, and null profiles`() = runTest {
        // Arrange
        val tenantId = UUID.randomUUID()
        val roleId = UUID.randomUUID()
        val permissionId = UUID.randomUUID()

        coEvery { userRepository.getCurrentUserProfile(userId) } returns CurrentUserProjection(
            userId = userId,
            email = "amina@example.com",
            firstName = "Amina",
            lastName = "Bello",
            phone = "08011112222",
            status = "active", referenceNo = "FX-FRM-000001",
            tenant = Json.of("""{"id":"$tenantId","name":"Farmerxential","slug":"farmerxential-org","status":"ACTIVE","type":"COMPANY"}"""),
            roles = Json.of("""[{"id":"$roleId","name":"FARMER","description":"Farmer role","permissions":[{"id":"$permissionId","name":"FARMERS_READ","description":"Read farmers"}]}]"""),
            extensionWorker = null,
            farmer = null,
            officeProfile = null
        )

        // Act
        val result = useCase.execute(userId.toString())

        // Assert
        assertEquals("Amina", result.firstName)
        assertEquals("farmerxential-org", result.tenant?.slug)
        assertEquals(1, result.roles.size)
        assertEquals("FARMER", result.roles.first().name)
        assertEquals("FARMERS_READ", result.roles.first().permissions.first().name)
        assertNull(result.extensionWorkerProfile)
        assertNull(result.farmerProfile)
        assertNull(result.officeProfile)
    }

    @Test
    fun `deserializes farmer profile with nested region`() = runTest {
        val regionId = UUID.randomUUID()
        coEvery { userRepository.getCurrentUserProfile(userId) } returns CurrentUserProjection(
            userId = userId, email = null, firstName = "Farmer", lastName = "Two",
            phone = "080", status = "active", referenceNo = "FX-FRM-000001",
            tenant = null, roles = Json.of("[]"), extensionWorker = null,
            farmer = Json.of("""{"verificationStatus":"APPROVED","vulnerabilityScore":42.0,"regionId":"$regionId","region":{"id":"$regionId","name":"Kaduna Central","district":"Kaduna North"}}"""),
            officeProfile = null
        )

        val result = useCase.execute(userId.toString())

        assertEquals("APPROVED", result.farmerProfile?.verificationStatus)
        assertEquals("Kaduna Central", result.farmerProfile?.region?.name)
    }

    @Test
    fun `deserializes extension worker profile with region and specialties`() = runTest {
        val regionId = UUID.randomUUID()
        val specialtyId = UUID.randomUUID()
        coEvery { userRepository.getCurrentUserProfile(userId) } returns CurrentUserProjection(
            userId = userId, email = null, firstName = "Agent", lastName = "One",
            phone = "080", status = "active", referenceNo = "FX-FRM-000001",
            tenant = null, roles = Json.of("[]"),
            extensionWorker = Json.of("""{"regionId":"$regionId","activeCases":5,"region":{"id":"$regionId","name":"Kano South","district":"Kano"},"specialties":[{"id":"$specialtyId","name":"Irrigation","description":null}]}"""),
            farmer = null, officeProfile = null
        )

        val result = useCase.execute(userId.toString())

        assertEquals(5, result.extensionWorkerProfile?.activeCases)
        assertEquals("Kano South", result.extensionWorkerProfile?.region?.name)
        assertEquals("Irrigation", result.extensionWorkerProfile?.specialties?.first()?.name)
    }

    @Test
    fun `deserializes office profile`() = runTest {
        coEvery { userRepository.getCurrentUserProfile(userId) } returns CurrentUserProjection(
            userId = userId, email = null, firstName = "Office", lastName = "User",
            phone = "080", status = "active", referenceNo = "FX-FRM-000001",
            tenant = null, roles = Json.of("[]"), extensionWorker = null, farmer = null,
            officeProfile = Json.of("""{"employeeCode":"EMP-1","jobTitle":"Coordinator","department":null,"designation":null}""")
        )

        val result = useCase.execute(userId.toString())

        assertEquals("EMP-1", result.officeProfile?.employeeCode)
        assertEquals("Coordinator", result.officeProfile?.jobTitle)
    }
}
