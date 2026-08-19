package com.farmerxential.agri.modules.specialties.domain.usecase

import com.farmerxential.agri.core.cache.CacheService
import com.farmerxential.agri.core.cache.getOrLoad
import com.farmerxential.agri.core.config.CacheProperties
import com.farmerxential.agri.core.observability.AuditRecorder
import com.farmerxential.agri.core.observability.auditDiff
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
    private val cacheProperties: CacheProperties,
    private val auditRecorder: AuditRecorder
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
        ).also { saved ->
            evict()
            audit(saved, "CREATE", null)
        }

    override suspend fun updateSpecialty(id: UUID, request: UpdateSpecialtyRequest): Specialty {
        val existing = specialtyRepository.findById(id) ?: throw IllegalArgumentException("Specialty not found: $id")
        val updated = existing.copy(
            name = request.name ?: existing.name,
            description = request.description ?: existing.description
        )
        return specialtyRepository.save(updated).also { saved ->
            evict()
            audit(saved, "UPDATE", auditDiff(existing, saved, DIFFED_FIELDS))
        }
    }

    override suspend fun deleteSpecialty(id: UUID) {
        val existing = specialtyRepository.findById(id) ?: throw IllegalArgumentException("Specialty not found: $id")
        specialtyRepository.deleteById(id)
        evict()
        // Captured before the row is gone: afterwards there is nothing left to resolve the name from.
        audit(existing, "DELETE", null)
    }

    /** Best-effort: a specialty edit must not fail because the record of it could not be written. */
    private suspend fun audit(specialty: Specialty, actionType: String, changes: String?) {
        runCatching {
            auditRecorder.recordChange(
                entityType = "specialty",
                entityLabel = specialty.name,
                actionType = actionType,
                resourceId = specialty.id?.toString(),
                changes = changes,
            )
        }
    }

    private suspend fun evict() = cache.evict(CACHE_NAME, CACHE_KEY)

    private companion object {
        val DIFFED_FIELDS = mapOf<String, (Specialty) -> Any?>(
            "name" to { s -> s.name },
            "description" to { s -> s.description },
        )

        const val CACHE_NAME = "specialties"
        const val CACHE_KEY = "all"
    }
}
