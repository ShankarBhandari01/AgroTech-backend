package com.farmerxential.agri.modules.specialties.data.repository

import com.farmerxential.agri.modules.specialties.data.entity.SpecialtyEntity
import com.farmerxential.agri.modules.specialties.domain.model.Specialty
import com.farmerxential.agri.modules.specialties.domain.port.SpecialtyRepositoryPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class SpecialtyRepositoryAdapter(
    private val repository: SpecialtyR2dbcRepository
) : SpecialtyRepositoryPort {

    override fun findAll(): Flow<Specialty> = repository.findAll().map { it.toDomain() }

    override suspend fun findById(id: UUID): Specialty? = repository.findById(id)?.toDomain()

    override suspend fun save(specialty: Specialty): Specialty = repository.save(specialty.toEntity()).toDomain()

    override suspend fun deleteById(id: UUID) = repository.deleteById(id)

    override fun findSpecialtiesByWorkerId(workerId: UUID): Flow<Specialty> =
        repository.findSpecialtiesByWorkerId(workerId).map { it.toDomain() }

    private fun SpecialtyEntity.toDomain() = Specialty(id = id, name = name, description = description, createdAt = createdAt)

    private fun Specialty.toEntity() = SpecialtyEntity(id = id, name = name, description = description, createdAt = createdAt)
}
