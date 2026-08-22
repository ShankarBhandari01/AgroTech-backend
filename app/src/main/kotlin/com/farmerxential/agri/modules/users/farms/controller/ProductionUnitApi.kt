package com.farmerxential.agri.modules.users.farms.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.core.security.CurrentTenant
import com.farmerxential.agri.modules.users.farms.dto.request.FarmRequest
import com.farmerxential.agri.modules.users.farms.dto.response.FarmResponse
import com.farmerxential.agri.modules.users.farms.dto.response.ProductionUnitRow
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import java.util.UUID

/**
 * The admin workspace over every production unit in a tenant — crop plots, fish ponds and livestock
 * holdings alike.
 *
 * **There is no create.** `farms.farmer_profile_id` is `NOT NULL`, so a unit without a farmer is not
 * a state the schema can hold; new ones are added by registering or editing their farmer. Nor is
 * there a fish- or livestock-specific route: both are keyed by `farm_id` and are edited through the
 * unit that locates them.
 *
 * Gated on the farmers permissions, which already exist and are already granted — a farm is a
 * farmer's, and someone who may edit the farmer may edit what they produce.
 */
@Tag(name = "Production units", description = "Admin view of every crop plot, fish pond and livestock holding")
@RequestMapping("/admin-dashboard/production-units")
interface ProductionUnitApi {

    @Operation(summary = "List production units in the tenant, filtered and paged")
    @GetMapping
    @PreAuthorize(Authz.FARMERS_READ)
    suspend fun list(
        @CurrentTenant tenantId: String,
        @RequestParam(required = false) type: String? = null,
        @RequestParam(required = false) state: String? = null,
        @RequestParam(required = false) lga: String? = null,
        @RequestParam(required = false) search: String? = null,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "20") limit: Int
    ): ApiResponse<PagedResponse<ProductionUnitRow>>

    @Operation(summary = "One production unit with everything captured about it")
    @GetMapping("/{id}")
    @PreAuthorize(Authz.FARMERS_READ)
    suspend fun detail(@CurrentTenant tenantId: String, @PathVariable id: UUID): ApiResponse<FarmResponse>

    @Operation(summary = "Edit a production unit")
    @PatchMapping("/{id}")
    @PreAuthorize(Authz.FARMERS_UPDATE)
    suspend fun update(
        @CurrentTenant tenantId: String,
        @PathVariable id: UUID,
        @Valid @RequestBody request: FarmRequest
    ): ApiResponse<FarmResponse>

    @Operation(summary = "Delete a production unit and everything captured about it")
    @DeleteMapping("/{id}")
    @PreAuthorize(Authz.FARMERS_DELETE)
    suspend fun delete(@CurrentTenant tenantId: String, @PathVariable id: UUID): ApiResponse<Nothing>
}
