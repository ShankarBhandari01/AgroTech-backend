package com.farmerxential.agri.modules.specialties.domain.port

import com.farmerxential.agri.modules.specialties.domain.model.Specialty
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface SpecialtyRepositoryPort {
    fun findAll(): Flow<Specialty>
    suspend fun findById(id: UUID): Specialty?
    suspend fun save(specialty: Specialty): Specialty
    suspend fun deleteById(id: UUID)
    fun findSpecialtiesByWorkerId(workerId: UUID): Flow<Specialty>
}
