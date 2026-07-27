package com.farmerxential.agri.modules.specialties.domain.usecase

import com.farmerxential.agri.modules.specialties.domain.model.Specialty
import com.farmerxential.agri.modules.specialties.domain.port.SpecialtyRepositoryPort
import com.farmerxential.agri.modules.specialties.dto.request.CreateSpecialtyRequest
import com.farmerxential.agri.modules.specialties.dto.request.UpdateSpecialtyRequest
import kotlinx.coroutines.flow.Flow
import org.springframework.stereotype.Service
import java.time.LocalDateTime
import java.util.UUID

interface SpecialtyService {
    fun getAllSpecialties(): Flow<Specialty>
    suspend fun createSpecialty(request: CreateSpecialtyRequest): Specialty
    suspend fun updateSpecialty(id: UUID, request: UpdateSpecialtyRequest): Specialty
    suspend fun deleteSpecialty(id: UUID)
}

/** Specialties are a global lookup table, not tenant-scoped — matches Nest's own AdminDashboardRepository.getSpecialties/createSpecialty/etc. */
@Service
class SpecialtyServiceImpl(
    private val specialtyRepository: SpecialtyRepositoryPort
) : SpecialtyService {
    override fun getAllSpecialties(): Flow<Specialty> = specialtyRepository.findAll()

    override suspend fun createSpecialty(request: CreateSpecialtyRequest): Specialty =
        specialtyRepository.save(
            Specialty(id = null, name = request.name, description = request.description ?: "", createdAt = LocalDateTime.now())
        )

    override suspend fun updateSpecialty(id: UUID, request: UpdateSpecialtyRequest): Specialty {
        val existing = specialtyRepository.findById(id) ?: throw IllegalArgumentException("Specialty not found: $id")
        val updated = existing.copy(
            name = request.name ?: existing.name,
            description = request.description ?: existing.description
        )
        return specialtyRepository.save(updated)
    }

    override suspend fun deleteSpecialty(id: UUID) {
        specialtyRepository.findById(id) ?: throw IllegalArgumentException("Specialty not found: $id")
        specialtyRepository.deleteById(id)
    }
}
