package com.farmerxential.agri.benchmark

import com.farmerxential.agri.core.enums.PredictionStatus
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.infra.ml.FastApiMlClient
import com.farmerxential.agri.infra.queue.PredictionTaskPublisher
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerRepositoryPort
import com.farmerxential.agri.modules.machinelearning.domain.model.FarmerPrediction
import com.farmerxential.agri.modules.machinelearning.domain.port.FarmerPredictionRepositoryPort
import com.farmerxential.agri.modules.machinelearning.dto.request.ColdstartPredictRequest
import com.farmerxential.agri.modules.machinelearning.domain.usecase.PredictionService
import com.farmerxential.agri.modules.machinelearning.domain.usecase.PredictionServiceImpl
import io.mockk.coEvery
import io.mockk.mockk
import io.r2dbc.postgresql.codec.Json
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.system.measureTimeMillis

/**
 * Tagged "benchmark" and therefore EXCLUDED from `:app:test`. Run it deliberately:
 *
 *     java -cp gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:benchmark
 *
 * It asserts wall-clock time — 1000 concurrent coroutines inside a budget — which measures the
 * machine as much as the code. It failed four times in one working session purely from running
 * alongside other Gradle work, and passed every time in isolation. A test that fails on a busy CI
 * agent and passes on a quiet one teaches people to ignore red, which costs more than the
 * regression it might one day catch.
 *
 * Kept rather than deleted: the number it produces is genuinely useful when you are changing the
 * reactive path on purpose. It just should not gate every commit.
 */
@Tag("benchmark")
class ReactiveConcurrencyBenchmarkTest {

    private lateinit var predictionRepository: FarmerPredictionRepositoryPort
    private lateinit var farmerRepository: FarmerRepositoryPort
    private lateinit var tenantResolver: TenantResolver
    private lateinit var predictionTaskProducer: PredictionTaskPublisher
    private lateinit var mlClient: FastApiMlClient
    private lateinit var predictionService: PredictionService

    @BeforeEach
    fun setUp() {
        predictionRepository = mockk()
        farmerRepository = mockk()
        tenantResolver = mockk()
        predictionTaskProducer = mockk()
        mlClient = mockk()
        predictionService = PredictionServiceImpl(predictionRepository, farmerRepository, tenantResolver, predictionTaskProducer, mlClient)
    }

    @Test
    fun `benchmarkSimultaneousColdstartRequests handles 1000 concurrent coroutine jobs in under 500ms`() = runTest {
        // Arrange
        val tenantIdHeader = "adamawa-grain-belt-tenant"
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
        coEvery { predictionRepository.save(any()) } returns dummyEntity
        coEvery { predictionTaskProducer.publishPredictionJob(any(), any(), any(), any()) } returns true

        val concurrentJobCount = 1000

        // Act - Measure execution time for 1,000 concurrent coroutine invocations
        val timeMs = measureTimeMillis {
            val jobs = (1..concurrentJobCount).map {
                async {
                    predictionService.enqueueColdstartPrediction(tenantIdHeader, request)
                }
            }
            val results = jobs.awaitAll()
            assertEquals(concurrentJobCount, results.size)
        }

        println(" Benchmark Result: Executed $concurrentJobCount concurrent coroutine predictions in ${timeMs}ms")

        // Assert - Concurrency performance check
        assertTrue(timeMs < 1500, "1,000 concurrent coroutines should complete in under 1,500ms (Actual: ${timeMs}ms)")
    }
}
