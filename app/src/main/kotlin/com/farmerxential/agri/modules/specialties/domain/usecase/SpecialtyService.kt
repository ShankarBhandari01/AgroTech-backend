package com.farmerxential.agri.modules.specialties.domain.usecase

import com.farmerxential.agri.modules.specialties.domain.model.Specialty
import com.farmerxential.agri.modules.specialties.dto.request.CreateSpecialtyRequest
import com.farmerxential.agri.modules.specialties.dto.request.UpdateSpecialtyRequest
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface SpecialtyService {
    fun getAllSpecialties(): Flow<Specialty>
    suspend fun createSpecialty(request: CreateSpecialtyRequest): Specialty
    suspend fun updateSpecialty(id: UUID, request: UpdateSpecialtyRequest): Specialty
    suspend fun deleteSpecialty(id: UUID)
}
