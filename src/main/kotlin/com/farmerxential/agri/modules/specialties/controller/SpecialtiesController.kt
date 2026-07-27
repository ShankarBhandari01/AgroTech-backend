package com.farmerxential.agri.modules.specialties.controller

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.specialties.domain.model.Specialty
import com.farmerxential.agri.modules.specialties.dto.request.CreateSpecialtyRequest
import com.farmerxential.agri.modules.specialties.dto.request.UpdateSpecialtyRequest
import com.farmerxential.agri.modules.specialties.domain.usecase.SpecialtyService
import jakarta.validation.Valid
import kotlinx.coroutines.flow.toList
import org.springframework.http.HttpStatus
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.web.bind.annotation.*
import java.util.UUID

/** Mounted at /admin-dashboard/specialties — same URL surface as before the god-controller split, just owned by the specialties module now. */
@RestController
@RequestMapping("/admin-dashboard/specialties")
@PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
class SpecialtiesController(
    private val specialtyService: SpecialtyService
) {

    @GetMapping
    suspend fun getSpecialties(): ApiResponse<List<Specialty>> {
        val list = specialtyService.getAllSpecialties().toList()
        return ApiResponse(success = true, message = "Specialties fetched successfully.", data = list)
    }

    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    suspend fun createSpecialty(@Valid @RequestBody request: CreateSpecialtyRequest): ApiResponse<Specialty> {
        val data = specialtyService.createSpecialty(request)
        return ApiResponse(success = true, message = "Specialty created successfully.", data = data)
    }

    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER')")
    @PatchMapping("/{id}")
    suspend fun updateSpecialty(@PathVariable id: UUID, @Valid @RequestBody request: UpdateSpecialtyRequest): ApiResponse<Specialty> {
        val data = specialtyService.updateSpecialty(id, request)
        return ApiResponse(success = true, message = "Specialty updated successfully.", data = data)
    }

    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','OWNER')")
    @DeleteMapping("/{id}")
    suspend fun deleteSpecialty(@PathVariable id: UUID): ApiResponse<Nothing> {
        specialtyService.deleteSpecialty(id)
        return ApiResponse(success = true, message = "Specialty deleted successfully.")
    }
}
