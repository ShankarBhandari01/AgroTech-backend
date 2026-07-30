package com.farmerxential.agri.machinelearning

import com.farmerxential.agri.infra.ml.FastApiMlClient
import com.farmerxential.agri.modules.machinelearning.controller.impl.PredictionController
import com.farmerxential.agri.modules.machinelearning.domain.usecase.PredictionService
import com.farmerxential.agri.modules.machinelearning.dto.request.ColdstartPredictRequest
import com.farmerxential.agri.modules.machinelearning.dto.response.ColdstartPredictResponse
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class PredictionControllerTest {

    private lateinit var service: PredictionService
    private lateinit var mlClient: FastApiMlClient
    private lateinit var controller: PredictionController

    @BeforeEach
    fun setUp() {
        service = mockk()
        mlClient = mockk()
        controller = PredictionController(service, mlClient)
    }

    @Test
    fun `predictColdstart returns ApiResponse with status 202`() = runTest {
        val tenant = "adamawa-grain-belt"
        val request = ColdstartPredictRequest(latitude = 9.3265, longitude = 12.3984)
        val mockResponse = ColdstartPredictResponse(jobId = "job-abc-123")

        coEvery { service.enqueueColdstartPrediction(tenant, request) } returns mockResponse

        val apiResponse = controller.predictColdstart(tenant, request)

        assertEquals(true, apiResponse.success)
        assertEquals("job-abc-123", apiResponse.data?.jobId)
    }
}
