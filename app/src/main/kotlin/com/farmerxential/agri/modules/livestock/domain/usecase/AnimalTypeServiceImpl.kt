package com.farmerxential.agri.modules.livestock.domain.usecase

import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.modules.livestock.domain.model.AnimalType
import com.farmerxential.agri.modules.livestock.domain.port.AnimalTypeRepositoryPort
import kotlinx.coroutines.flow.Flow
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException
import java.math.BigDecimal
import java.util.UUID

/**
 * The animal-type catalogue, and the tropical-livestock-unit factor each type is weighed by.
 *
 * Global, like crops: no `tenant_id`, so a type added here is available to every organisation. The
 * factor is the reason this is managed at all rather than hardcoded — see [AnimalType].
 */
@Service
class AnimalTypeServiceImpl(
    private val repository: AnimalTypeRepositoryPort
) : AnimalTypeService {

    override fun getAll(): Flow<AnimalType> = repository.findAll()

    override suspend fun page(search: String?, page: Int, limit: Int): PagedResponse<AnimalType> {
        val safePage = maxOf(page, 1)
        val safeLimit = limit.coerceIn(1, 200)
        val term = search?.trim()?.ifEmpty { null }
        return PagedResponse(
            data = repository.findPage(term, safeLimit, (safePage - 1) * safeLimit),
            page = safePage,
            limit = safeLimit,
            total = repository.countMatching(term),
        )
    }

    /**
     * Idempotent by name, like crops — but only when the factor agrees.
     *
     * Two "Goats" would split one farmer's herd across two types and halve it in the score, so a
     * duplicate name is never created. A request that reuses the name with a DIFFERENT weight is a
     * different intention, though — probably a correction — and silently returning the old row would
     * look like it had been applied. That is a 409 telling them to edit the existing type.
     */
    override suspend fun create(name: String, tluFactor: BigDecimal): AnimalType {
        val trimmed = name.requireName()
        tluFactor.requireUsableFactor()

        val existing = repository.findByNameIgnoreCase(trimmed)
        if (existing != null) {
            if (existing.tluFactor.compareTo(tluFactor) == 0) return existing
            throw ResponseStatusException(
                HttpStatus.CONFLICT,
                "'$trimmed' already exists with a TLU factor of ${existing.tluFactor}. " +
                    "Edit that type rather than adding a second one."
            )
        }
        return repository.save(AnimalType(name = trimmed, tluFactor = tluFactor))
    }

    override suspend fun update(id: UUID, name: String?, tluFactor: BigDecimal?): AnimalType {
        val existing = repository.findById(id)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "No such animal type")

        val newName = name?.requireName() ?: existing.name
        val newFactor = tluFactor?.also { it.requireUsableFactor() } ?: existing.tluFactor

        // Renaming must not be the back door to the duplicate `create` refuses.
        val clash = repository.findByNameIgnoreCase(newName)
        if (clash != null && clash.id != id) {
            throw ResponseStatusException(HttpStatus.CONFLICT, "An animal type called '$newName' already exists")
        }
        return repository.save(existing.copy(name = newName, tluFactor = newFactor))
    }

    /**
     * Refuses rather than cascades, like crops — and the stakes are higher here: a
     * `livestock_animals` row is a herd a field agent counted, and deleting the type would take the
     * count with it.
     */
    override suspend fun delete(id: UUID) {
        val inUse = repository.usageCount(id)
        if (inUse > 0) {
            throw ResponseStatusException(
                HttpStatus.CONFLICT,
                "This animal type is recorded against $inUse herd(s). Reassign them before deleting it."
            )
        }
        repository.deleteById(id)
    }

    private fun String.requireName(): String = trim().ifEmpty {
        throw ResponseStatusException(HttpStatus.BAD_REQUEST, "An animal type needs a name")
    }

    /**
     * A zero or negative factor would erase the animal from every roll-up without erroring — the
     * silent under-scoring this whole table exists to prevent. The DB has the same CHECK; this is
     * what turns it into a readable 400 rather than a constraint violation.
     */
    private fun BigDecimal.requireUsableFactor() {
        if (this <= BigDecimal.ZERO || this > BigDecimal("20")) {
            throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "A TLU factor must be greater than 0 and no more than 20 " +
                    "(1 TLU is a 250 kg animal — cattle are 0.7, poultry 0.01)"
            )
        }
    }
}
