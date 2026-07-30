package com.farmerxential.agri.infra.ml

import com.farmerxential.agri.infra.ml.dto.PythonColdstartPayload
import com.farmerxential.agri.infra.ml.dto.PythonFarmerPayload
import com.farmerxential.agri.infra.ml.dto.PythonMlResponse

/**
 * Interface contract for external FastAPI ML client operations.
 */
interface FastApiMlClient {
    suspend fun predictFarmer(payload: PythonFarmerPayload): PythonMlResponse
    suspend fun predictColdstart(payload: PythonColdstartPayload): PythonMlResponse
    suspend fun getHealth(): Map<String, String>
    suspend fun getCropHealth(): PythonMlResponse
}
