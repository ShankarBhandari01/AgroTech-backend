package com.farmerxential.agri.modules.specialties.domain.usecase

import com.farmerxential.agri.core.cache.CacheService
import com.farmerxential.agri.core.cache.getOrLoad
import com.farmerxential.agri.core.config.CacheProperties
import com.farmerxential.agri.modules.specialties.domain.model.Specialty
import com.farmerxential.agri.modules.specialties.domain.port.SpecialtyRepositoryPort
import com.farmerxential.agri.modules.specialties.dto.request.CreateSpecialtyRequest
import com.farmerxential.agri.modules.specialties.dto.request.UpdateSpecialtyRequest
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Service
import java.time.LocalDateTime
import java.util.UUID

/** Specialties are a global lookup table, not tenant-scoped — matches Nest's own AdminDashboardRepository.getSpecialties/createSpecialty/etc. */
@Service
class SpecialtyServiceImpl(
    private val specialtyRepository: SpecialtyRepositoryPort,
    private val cache: CacheService,
    private val cacheProperties: CacheProperties
) : SpecialtyService {

    /**
     * Unscoped cache, matching the table: specialties have no tenant column, so there is one list
     * for every organisation and one entry to evict when it changes. See RegionServiceImpl for the
     * same reasoning at length.
     */
    override suspend fun getAllSpecialties(): List<Specialty> =
        cache.getOrLoad(CACHE_NAME, CACHE_KEY, cacheProperties.referenceData) {
            specialtyRepository.findAll().toList()
        }

    override suspend fun createSpecialty(request: CreateSpecialtyRequest): Specialty =
        specialtyRepository.save(
            Specialty(id = null, name = request.name, description = request.description ?: "", createdAt = LocalDateTime.now())
        ).also { evict() }

    override suspend fun updateSpecialty(id: UUID, request: UpdateSpecialtyRequest): Specialty {
        val existing = specialtyRepository.findById(id) ?: throw IllegalArgumentException("Specialty not found: $id")
        val updated = existing.copy(
            name = request.name ?: existing.name,
            description = request.description ?: existing.description
        )
        return specialtyRepository.save(updated).also { evict() }
    }

    override suspend fun deleteSpecialty(id: UUID) {
        specialtyRepository.findById(id) ?: throw IllegalArgumentException("Specialty not found: $id")
        specialtyRepository.deleteById(id)
        evict()
    }

    private suspend fun evict() = cache.evict(CACHE_NAME, CACHE_KEY)

    private companion object {
        const val CACHE_NAME = "specialties"
        const val CACHE_KEY = "all"
    }
}
