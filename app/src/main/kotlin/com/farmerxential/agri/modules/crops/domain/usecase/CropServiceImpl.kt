package com.farmerxential.agri.modules.crops.domain.usecase

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.crops.domain.model.Crop
import com.farmerxential.agri.modules.crops.domain.port.CropRepositoryPort
import kotlinx.coroutines.flow.Flow
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

/**
 * The crops reference list.
 *
 * This list is **global**: there is no `tenant_id` on `crops`, so a crop added here appears in every
 * tenant's registration picker and one removed disappears from all of them. That matches how
 * `specialties` and `regions` already work, and the endpoints are gated to managers — but it is the
 * reason `create` is idempotent and `delete` refuses rather than cascades.
 */
@Service
class CropServiceImpl(
    private val cropRepository: CropRepositoryPort
) : CropService {

    override fun getAllCrops(): Flow<Crop> = cropRepository.findAll()

    override suspend fun page(search: String?, page: Int, limit: Int): PagedResponse<Crop> {
        val safePage = maxOf(page, 1)
        // Bounded server-side: a client asking for limit=100000 would otherwise defeat the point of
        // paging at all.
        val safeLimit = limit.coerceIn(1, 200)
        val term = search?.trim()?.ifEmpty { null }
        return PagedResponse(
            data = cropRepository.findPage(term, safeLimit, (safePage - 1) * safeLimit),
            page = safePage,
            limit = safeLimit,
            total = cropRepository.countMatching(term),
        )
    }

    /**
     * Idempotent by name. The admin's intent is "there should be a maize", and that is satisfied by
     * an existing row: a second one would split every count that groups by crop and put two identical
     * chips in the picker.
     */
    override suspend fun create(name: String): Crop {
        val trimmed = name.requireCropName()
        return cropRepository.findByNameIgnoreCase(trimmed) ?: cropRepository.save(Crop(name = trimmed))
    }

    override suspend fun rename(id: UUID, name: String): Crop {
        val trimmed = name.requireCropName()
        val existing = cropRepository.findById(id)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "No such crop")

        // Renaming must not be the back door to the duplicate `create` refuses. Matching THIS crop is
        // fine and is the likeliest reason to rename one at all — correcting its own spelling.
        val clash = cropRepository.findByNameIgnoreCase(trimmed)
        if (clash != null && clash.id != id) {
            throw ResponseStatusException(HttpStatus.CONFLICT, "A crop called '$trimmed' already exists")
        }
        return cropRepository.save(existing.copy(name = trimmed))
    }

    /**
     * Refuses rather than cascades. `farm_crops` is what a field agent recorded a farmer as growing
     * and `crop_health` is measured data; neither is ours to erase because a name was being tidied.
     * The count is the useful part of the message — it says how much work reassigning would be.
     */
    override suspend fun delete(id: UUID) {
        val inUse = cropRepository.usageCount(id)
        if (inUse > 0) {
            throw ResponseStatusException(
                HttpStatus.CONFLICT,
                "This crop is recorded against $inUse farm or crop-health record(s). " +
                    "Reassign them before deleting it."
            )
        }
        cropRepository.deleteById(id)
    }

    private fun String.requireCropName(): String = trim().ifEmpty {
        throw ResponseStatusException(HttpStatus.BAD_REQUEST, "A crop needs a name")
    }
}
