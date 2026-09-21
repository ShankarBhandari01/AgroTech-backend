package com.farmerxential.agri.infra.ml

import com.farmerxential.agri.infra.ml.dto.PythonColdstartPayload
import com.farmerxential.agri.infra.ml.dto.PythonFarmerPayload
import com.farmerxential.agri.infra.ml.dto.PythonMlResponse
import com.farmerxential.agri.infra.ml.dto.PythonCropHealthResponse
import com.farmerxential.agri.infra.ml.dto.PythonOutcomeAck
import com.farmerxential.agri.infra.ml.dto.PythonOutcomePayload

/**
 * Interface contract for external FastAPI ML client operations.
 */
interface FastApiMlClient {
    suspend fun predictFarmer(payload: PythonFarmerPayload): PythonMlResponse
    suspend fun predictColdstart(payload: PythonColdstartPayload): PythonMlResponse
    suspend fun getHealth(): Map<String, String>

    /**
     * Crop Health Index for a location. Now coordinate-scoped: the endpoint used to return
     * `random` values with no inputs at all, and returns a real Sentinel-2 measurement against the
     * field's own 12-month history instead — which requires knowing which field.
     */
    suspend fun getCropHealth(latitude: Double, longitude: Double): PythonCropHealthResponse

    /**
     * Report what actually happened to a field. This is the label stream the ML service needs
     * before any of its models can be trained on real outcomes rather than proxies.
     */
    suspend fun recordOutcome(payload: PythonOutcomePayload): PythonOutcomeAck
}
