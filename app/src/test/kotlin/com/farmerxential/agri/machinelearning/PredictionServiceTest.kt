package com.farmerxential.agri.machinelearning

import com.farmerxential.agri.core.enums.PredictionStatus
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.users.farmers.domain.model.Farmer
import com.farmerxential.agri.infra.ml.FastApiMlClient
import com.farmerxential.agri.infra.queue.PredictionTaskPublisher
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerRepositoryPort
import com.farmerxential.agri.modules.machinelearning.domain.model.FarmerPrediction
import com.farmerxential.agri.modules.machinelearning.domain.port.FarmerPredictionRepositoryPort
import com.farmerxential.agri.modules.machinelearning.dto.request.ColdstartPredictRequest
import com.farmerxential.agri.modules.machinelearning.dto.request.FarmerPredictRequest
import com.farmerxential.agri.modules.machinelearning.domain.usecase.PredictionService
import com.farmerxential.agri.modules.machinelearning.domain.usecase.PredictionServiceImpl
import io.mockk.coEvery
import io.r2dbc.postgresql.codec.Json
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.UUID

class PredictionServiceTest {

    private lateinit var repository: FarmerPredictionRepositoryPort
    private lateinit var farmerRepository: FarmerRepositoryPort
    private lateinit var tenantResolver: TenantResolver
    private lateinit var predictionTaskProducer: PredictionTaskPublisher
    private lateinit var mlClient: FastApiMlClient
    private lateinit var service: PredictionService

    @BeforeEach
    fun setUp() {
        repository = mockk()
        farmerRepository = mockk()
        tenantResolver = mockk()
        predictionTaskProducer = mockk()
        mlClient = mockk()
        service = PredictionServiceImpl(repository, farmerRepository, tenantResolver, predictionTaskProducer, mlClient)
    }

    @Test
    fun `enqueueColdstartPrediction saves entity, publishes job, and returns job ID`() = runTest {
        // Arrange
        val tenantIdHeader = "test-tenant-100"
        val tenantUuid = UUID.randomUUID()
        val request = ColdstartPredictRequest(
            latitude = 9.3265,
            longitude = 12.3984,
            state = "Adamawa State",
            cropType = "Maize"
        )
        val dummyId = UUID.randomUUID()
        val dummyEntity = FarmerPrediction(
            id = dummyId,
            tenantId = tenantUuid,
            entityId = "coldstart-9.3265-12.3984",
            status = PredictionStatus.QUEUED.dbValue,
            input = Json.of("{}")
        )

        coEvery { tenantResolver.resolve(tenantIdHeader) } returns tenantUuid
        coEvery { repository.save(any()) } returns dummyEntity
        coEvery { predictionTaskProducer.publishPredictionJob(any(), any(), any(), any()) } returns true

        // Act
        val response = service.enqueueColdstartPrediction(tenantIdHeader, request)

        // Assert
        assertNotNull(response)
        assertEquals(dummyId.toString(), response.jobId)
        assertEquals("processing", response.status)

        coVerify(exactly = 1) { repository.save(any()) }
        coVerify(exactly = 1) {
            predictionTaskProducer.publishPredictionJob(dummyId.toString(), tenantIdHeader, any(), any())
        }
    }

    @Test
    fun `enqueueFarmerRiskPrediction throws when the farmer does not exist`() = runTest {
        val farmerId = UUID.randomUUID()
        coEvery { farmerRepository.findByUserId(farmerId) } returns null
        coEvery { farmerRepository.findById(farmerId) } returns null

        org.junit.jupiter.api.assertThrows<IllegalArgumentException> {
            kotlinx.coroutines.runBlocking {
                service.enqueueFarmerRiskPrediction("test-tenant", farmerId, FarmerPredictRequest())
            }
        }
    }

    @Test
    fun `enqueueFarmerRiskPrediction saves entity, publishes job, and returns queued status`() = runTest {
        // Arrange
        val tenantIdHeader = "test-tenant-100"
        val tenantUuid = UUID.randomUUID()
        val farmerId = UUID.randomUUID()
        val dummyId = UUID.randomUUID()
        val dummyEntity = FarmerPrediction(
            id = dummyId, tenantId = tenantUuid, farmerId = farmerId, entityId = farmerId.toString(),
            status = PredictionStatus.QUEUED.dbValue, input = Json.of("{}")
        )

        coEvery { farmerRepository.findByUserId(farmerId) } returns Farmer(userId = farmerId, tenantId = tenantUuid)
        coEvery { tenantResolver.resolve(tenantIdHeader) } returns tenantUuid
        coEvery { repository.save(any()) } returns dummyEntity
        coEvery { predictionTaskProducer.publishPredictionJob(any(), any(), any(), any()) } returns true

        // Act
        val response = service.enqueueFarmerRiskPrediction(tenantIdHeader, farmerId, FarmerPredictRequest())

        // Assert
        assertEquals(dummyId.toString(), response.jobId)
        assertEquals(PredictionStatus.QUEUED.dbValue, response.status)
        coVerify(exactly = 1) { predictionTaskProducer.publishPredictionJob(dummyId.toString(), tenantIdHeader, any(), any()) }
    }

    @Test
    fun `getPredictionStatus returns the persisted status and result`() = runTest {
        // Arrange
        val jobId = UUID.randomUUID()
        val entity = FarmerPrediction(
            id = jobId, tenantId = UUID.randomUUID(), entityId = "x", status = PredictionStatus.COMPLETED.dbValue,
            input = Json.of("{}"), result = Json.of("{\"ok\":true}")
        )
        coEvery { repository.findById(jobId) } returns entity

        // Act
        val result = service.getPredictionStatus(jobId.toString())

        // Assert
        assertEquals(PredictionStatus.COMPLETED.dbValue, result.status)
        assertNotNull(result.result)
    }

    @Test
    fun `getPredictionStatus throws for an unknown job ID`() = runTest {
        val jobId = UUID.randomUUID()
        coEvery { repository.findById(jobId) } returns null

        org.junit.jupiter.api.assertThrows<IllegalArgumentException> {
            kotlinx.coroutines.runBlocking {
                service.getPredictionStatus(jobId.toString())
            }
        }
    }
}
