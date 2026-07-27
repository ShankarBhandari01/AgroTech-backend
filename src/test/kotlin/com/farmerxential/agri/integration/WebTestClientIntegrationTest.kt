package com.farmerxential.agri.integration

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.enums.PredictionStatus
import com.farmerxential.agri.infra.database.config.R2dbcJsonJacksonModule
import com.farmerxential.agri.modules.machinelearning.controller.PredictionController
import com.farmerxential.agri.modules.machinelearning.domain.model.FarmerPrediction
import com.farmerxential.agri.modules.machinelearning.dto.request.ColdstartPredictRequest
import com.farmerxential.agri.modules.machinelearning.dto.response.ColdstartPredictResponse
import com.farmerxential.agri.modules.machinelearning.domain.usecase.PredictionService
import io.mockk.coEvery
import io.mockk.mockk
import io.r2dbc.postgresql.codec.Json
import kotlinx.coroutines.flow.flowOf
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.http.codec.json.Jackson2JsonEncoder
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder
import org.springframework.test.web.reactive.server.WebTestClient
import java.util.UUID

class WebTestClientIntegrationTest {

    private lateinit var predictionService: PredictionService
    private lateinit var webTestClient: WebTestClient

    @BeforeEach
    fun setUp() {
        predictionService = mockk()
        val controller = PredictionController(predictionService)
        // bindToController() doesn't load the app context, so neither Spring Boot's default
        // Jackson customizations (e.g. JavaTimeModule for LocalDateTime) nor the
        // R2dbcJsonJacksonModule bean (teaches Jackson to serialize jsonb Json-typed fields) are
        // registered — wire both into the SERVER-side codecs (the response body is encoded
        // inside the mock controller handler, not by the test client).
        val objectMapper = Jackson2ObjectMapperBuilder.json()
            .modulesToInstall(R2dbcJsonJacksonModule::class.java)
            .build<com.fasterxml.jackson.databind.ObjectMapper>()
        webTestClient = WebTestClient.bindToController(controller)
            .httpMessageCodecs { it.defaultCodecs().jackson2JsonEncoder(Jackson2JsonEncoder(objectMapper)) }
            .build()
    }

    @Test
    fun `POST coldstart predict endpoint returns 202 ACCEPTED with JSON payload`() {
        // Arrange
        val request = ColdstartPredictRequest(
            latitude = 9.3265,
            longitude = 12.3984,
            state = "Adamawa State",
            cropType = "Maize"
        )
        val mockResponse = ColdstartPredictResponse(
            jobId = "job-e2e-8888",
            status = "processing",
            message = "Coldstart coordinate analysis submitted"
        )

        coEvery { predictionService.enqueueColdstartPrediction(any(), any()) } returns mockResponse

        // Act & Assert
        webTestClient.post()
            .uri("/ml/coldstart/predict")
            .header("X-Tenant", "adamawa-tenant")
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(request)
            .exchange()
            .expectStatus().isAccepted
            .expectHeader().contentType(MediaType.APPLICATION_JSON)
            .expectBody()
            .jsonPath("$.success").isEqualTo(true)
            .jsonPath("$.data.jobId").isEqualTo("job-e2e-8888")
            .jsonPath("$.data.status").isEqualTo("processing")
    }

    @Test
    fun `GET predictions endpoint streams prediction history`() {
        // Arrange
        val tenantUuid = UUID.randomUUID()
        val entity = FarmerPrediction(
            id = UUID.randomUUID(),
            tenantId = tenantUuid,
            entityId = "coldstart-9.3265-12.3984",
            status = PredictionStatus.COMPLETED.dbValue,
            input = Json.of("{}")
        )

        coEvery { predictionService.getPredictionHistory(any()) } returns flowOf(entity)

        // Act & Assert
        webTestClient.get()
            .uri("/ml/predictions")
            .header("X-Tenant", "adamawa-tenant")
            .exchange()
            .expectStatus().isOk
            .expectHeader().contentType(MediaType.APPLICATION_JSON)
            .expectBody()
            .jsonPath("$[0].tenantId").isEqualTo(tenantUuid.toString())
            .jsonPath("$[0].status").isEqualTo(PredictionStatus.COMPLETED.dbValue)
    }
}
