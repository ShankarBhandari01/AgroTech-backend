package com.farmerxential.agri.modules.livestock.controller.impl

import com.farmerxential.agri.core.dto.ApiResponse
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.livestock.controller.AnimalTypesApi
import com.farmerxential.agri.modules.livestock.domain.model.AnimalType
import com.farmerxential.agri.modules.livestock.domain.usecase.AnimalTypeService
import com.farmerxential.agri.modules.livestock.dto.request.CreateAnimalTypeRequest
import com.farmerxential.agri.modules.livestock.dto.request.UpdateAnimalTypeRequest
import kotlinx.coroutines.flow.toList
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
class AnimalTypesController(
    private val animalTypeService: AnimalTypeService
) : AnimalTypesApi {

    override suspend fun getAnimalTypes(): ApiResponse<List<AnimalType>> {
        val list = animalTypeService.getAll().toList()
        return ApiResponse(success = true, message = "Animal types fetched successfully.", data = list)
    }

    override suspend fun getAnimalTypesPaged(
        @RequestParam(required = false) search: String?,
        @RequestParam page: Int,
        @RequestParam limit: Int
    ): ApiResponse<PagedResponse<AnimalType>> {
        val data = animalTypeService.page(search, page, limit)
        return ApiResponse(success = true, message = "Animal types fetched successfully.", data = data)
    }

    override suspend fun createAnimalType(@RequestBody request: CreateAnimalTypeRequest): ApiResponse<AnimalType> {
        val data = animalTypeService.create(request.name, request.tluFactor)
        return ApiResponse(success = true, message = "Animal type created successfully.", data = data)
    }

    override suspend fun updateAnimalType(
        @PathVariable id: UUID,
        @RequestBody request: UpdateAnimalTypeRequest
    ): ApiResponse<AnimalType> {
        val data = animalTypeService.update(id, request.name, request.tluFactor)
        return ApiResponse(success = true, message = "Animal type updated successfully.", data = data)
    }

    override suspend fun deleteAnimalType(@PathVariable id: UUID): ApiResponse<Nothing> {
        animalTypeService.delete(id)
        return ApiResponse(success = true, message = "Animal type deleted successfully.")
    }
}
