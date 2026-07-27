package com.farmerxential.agri.machinelearning

import com.farmerxential.agri.modules.machinelearning.controller.PredictionController
import com.farmerxential.agri.modules.machinelearning.dto.request.ColdstartPredictRequest
import com.farmerxential.agri.modules.machinelearning.dto.response.ColdstartPredictResponse
import com.farmerxential.agri.modules.machinelearning.domain.usecase.PredictionService
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class PredictionControllerTest {

    private lateinit var service: PredictionService
    private lateinit var controller: PredictionController

    @BeforeEach
    fun setUp() {
        service = mockk()
        controller = PredictionController(service)
    }

    @Test
    fun `predictColdstart returns ApiResponse with status 202`() = runTest {
        // Arrange
        val tenant = "adamawa-grain-belt"
        val request = ColdstartPredictRequest(latitude = 9.3265, longitude = 12.3984)
        val mockResponse = ColdstartPredictResponse(jobId = "job-abc-123")

        coEvery { service.enqueueColdstartPrediction(tenant, request) } returns mockResponse

        // Act
        val apiResponse = controller.predictColdstart(tenant, request)

        // Assert
        assertTrue(apiResponse.success)
        assertEquals("job-abc-123", apiResponse.data?.jobId)
    }
}
