package com.farmerxential.agri.modules.specialties.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.specialties.domain.model.Specialty
import com.farmerxential.agri.modules.specialties.dto.request.CreateSpecialtyRequest
import com.farmerxential.agri.modules.specialties.dto.request.UpdateSpecialtyRequest
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.util.UUID

@Tag(name = "Specialties", description = "Extension agent field specialty catalog operations")
@RequestMapping("/admin-dashboard/specialties")
@PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
interface SpecialtiesApi {

    @Operation(summary = "Get list of all agent field specialties")
    @GetMapping
    suspend fun getSpecialties(): ApiResponse<List<Specialty>>

    @Operation(summary = "Create a new agent specialty")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createSpecialty(@Valid @RequestBody request: CreateSpecialtyRequest): ApiResponse<Specialty>

    @Operation(summary = "Update specialty details")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER')")
    @PatchMapping("/{id}")
    suspend fun updateSpecialty(@PathVariable id: UUID, @Valid @RequestBody request: UpdateSpecialtyRequest): ApiResponse<Specialty>

    @Operation(summary = "Delete specialty")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER')")
    @DeleteMapping("/{id}")
    suspend fun deleteSpecialty(@PathVariable id: UUID): ApiResponse<Nothing>
}
