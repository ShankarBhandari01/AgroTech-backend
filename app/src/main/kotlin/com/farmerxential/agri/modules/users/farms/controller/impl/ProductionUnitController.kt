package com.farmerxential.agri.modules.users.farms.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.users.farms.controller.ProductionUnitApi
import com.farmerxential.agri.modules.users.farms.domain.usecase.FarmService
import com.farmerxential.agri.modules.users.farms.dto.request.FarmRequest
import com.farmerxential.agri.modules.users.farms.dto.response.FarmResponse
import com.farmerxential.agri.modules.users.farms.dto.response.ProductionUnitRow
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

@RestController
class ProductionUnitController(
    private val farmService: FarmService
) : ProductionUnitApi {

    override suspend fun list(
        @CurrentTenant tenantId: String,
        @RequestParam(required = false) type: String?,
        @RequestParam(required = false) state: String?,
        @RequestParam(required = false) lga: String?,
        @RequestParam(required = false) search: String?,
        @RequestParam page: Int,
        @RequestParam limit: Int
    ): ApiResponse<PagedResponse<ProductionUnitRow>> {
        val data = farmService.listProductionUnits(tenantId.toTenantUuid(), type, state, lga, search, page, limit)
        return ApiResponse(success = true, message = "Production units fetched successfully.", data = data)
    }

    override suspend fun detail(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID
    ): ApiResponse<FarmResponse> {
        val data = farmService.getProductionUnit(tenantId.toTenantUuid(), id)
        return ApiResponse(success = true, message = "Production unit fetched successfully.", data = data)
    }

    override suspend fun update(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID,
        @RequestBody request: FarmRequest
    ): ApiResponse<FarmResponse> {
        val data = farmService.updateProductionUnit(tenantId.toTenantUuid(), id, request)
        return ApiResponse(success = true, message = "Production unit updated successfully.", data = data)
    }

    override suspend fun delete(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID
    ): ApiResponse<Nothing> {
        farmService.deleteProductionUnit(tenantId.toTenantUuid(), id)
        return ApiResponse(success = true, message = "Production unit deleted successfully.")
    }

    // @CurrentTenant resolves to the header's raw value. An unparseable one is the caller's mistake,
    // not a server fault, so it is a 400 rather than the 500 a bare UUID.fromString would raise.
    private fun String.toTenantUuid(): UUID =
        runCatching { UUID.fromString(this) }.getOrElse {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid tenant")
        }
}
