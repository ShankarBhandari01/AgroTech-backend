package com.farmerxential.agri.modules.specialties.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.modules.specialties.controller.SpecialtiesApi
import com.farmerxential.agri.modules.specialties.domain.model.Specialty
import com.farmerxential.agri.modules.specialties.domain.usecase.SpecialtyService
import com.farmerxential.agri.modules.specialties.dto.request.CreateSpecialtyRequest
import com.farmerxential.agri.modules.specialties.dto.request.UpdateSpecialtyRequest
import jakarta.validation.Valid
import kotlinx.coroutines.flow.toList
import org.springframework.web.bind.annotation.*
import java.util.UUID

@RestController
class SpecialtiesController(
    private val specialtyService: SpecialtyService
) : SpecialtiesApi {

    override suspend fun getSpecialties(): ApiResponse<List<Specialty>> {
        val list = specialtyService.getAllSpecialties().toList()
        return ApiResponse(success = true, message = "Specialties fetched successfully.", data = list)
    }

    override suspend fun createSpecialty(@Valid @RequestBody request: CreateSpecialtyRequest): ApiResponse<Specialty> {
        val data = specialtyService.createSpecialty(request)
        return ApiResponse(success = true, message = "Specialty created successfully.", data = data)
    }

    override suspend fun updateSpecialty(@PathVariable id: UUID, @Valid @RequestBody request: UpdateSpecialtyRequest): ApiResponse<Specialty> {
        val data = specialtyService.updateSpecialty(id, request)
        return ApiResponse(success = true, message = "Specialty updated successfully.", data = data)
    }

    override suspend fun deleteSpecialty(@PathVariable id: UUID): ApiResponse<Nothing> {
        specialtyService.deleteSpecialty(id)
        return ApiResponse(success = true, message = "Specialty deleted successfully.")
    }
}
