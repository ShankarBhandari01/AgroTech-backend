package com.farmerxential.agri.modules.specialties.domain.usecase

import com.farmerxential.agri.modules.specialties.domain.model.Specialty
import com.farmerxential.agri.modules.specialties.dto.request.CreateSpecialtyRequest
import com.farmerxential.agri.modules.specialties.dto.request.UpdateSpecialtyRequest
import java.util.UUID

interface SpecialtyService {
    suspend fun getAllSpecialties(): List<Specialty>
    suspend fun createSpecialty(request: CreateSpecialtyRequest): Specialty
    suspend fun updateSpecialty(id: UUID, request: UpdateSpecialtyRequest): Specialty
    suspend fun deleteSpecialty(id: UUID)
}
