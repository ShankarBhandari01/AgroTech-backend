package com.farmerxential.agri.modules.livestock.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.security.Authz
import com.farmerxential.agri.modules.livestock.domain.model.AnimalType
import com.farmerxential.agri.modules.livestock.dto.request.CreateAnimalTypeRequest
import com.farmerxential.agri.modules.livestock.dto.request.UpdateAnimalTypeRequest
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import java.util.UUID

/**
 * The animal-type catalogue a livestock holding records its herds against.
 *
 * **Global, like crops** — no `tenant_id`, so a type added here appears for every organisation.
 * Gated on the crops permissions rather than a new pair: this is the same kind of object (shared
 * agricultural reference data), and whoever curates one list curates the other.
 */
@Tag(name = "Animal types", description = "Livestock reference data and their TLU weights")
@RequestMapping("/admin-dashboard/animal-types")
interface AnimalTypesApi {

    @Operation(summary = "List animal types with their TLU factors")
    @GetMapping
    @PreAuthorize(Authz.CROPS_READ)
    suspend fun getAnimalTypes(): ApiResponse<List<AnimalType>>

    @Operation(summary = "One page of the animal-type catalogue, for administration")
    @GetMapping("/paged")
    @PreAuthorize(Authz.CROPS_READ)
    suspend fun getAnimalTypesPaged(
        @RequestParam(required = false) search: String? = null,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "10") limit: Int
    ): ApiResponse<PagedResponse<AnimalType>>

    @Operation(summary = "Add an animal type; its TLU factor is required, not defaulted")
    @PostMapping
    @PreAuthorize(Authz.CROPS_MANAGE)
    suspend fun createAnimalType(@Valid @RequestBody request: CreateAnimalTypeRequest): ApiResponse<AnimalType>

    @Operation(summary = "Rename an animal type or re-weight it")
    @PatchMapping("/{id}")
    @PreAuthorize(Authz.CROPS_MANAGE)
    suspend fun updateAnimalType(
        @PathVariable id: UUID,
        @Valid @RequestBody request: UpdateAnimalTypeRequest
    ): ApiResponse<AnimalType>

    @Operation(summary = "Delete an animal type; refused with a 409 if any herd is recorded against it")
    @DeleteMapping("/{id}")
    @PreAuthorize(Authz.CROPS_MANAGE)
    suspend fun deleteAnimalType(@PathVariable id: UUID): ApiResponse<Nothing>
}
