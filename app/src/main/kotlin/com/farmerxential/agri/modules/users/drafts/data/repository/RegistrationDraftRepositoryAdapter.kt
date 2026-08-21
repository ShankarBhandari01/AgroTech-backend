package com.farmerxential.agri.modules.users.drafts.data.repository

import com.farmerxential.agri.modules.users.drafts.data.entity.RegistrationDraftEntity
import com.farmerxential.agri.modules.users.drafts.domain.model.RegistrationDraft
import com.farmerxential.agri.modules.users.drafts.domain.port.RegistrationDraftRepositoryPort
import io.r2dbc.postgresql.codec.Json
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class RegistrationDraftRepositoryAdapter(
    private val repository: RegistrationDraftR2dbcRepository
) : RegistrationDraftRepositoryPort {

    override suspend fun create(
        tenantId: UUID,
        createdBy: UUID,
        payload: String,
        currentStep: Int
    ): RegistrationDraft {
        val id = UUID.randomUUID()
        repository.insert(
            id = id,
            tenantId = tenantId,
            createdBy = createdBy,
            payload = Json.of(payload),
            currentStep = currentStep
        )
        // Read back rather than assembling the result here: version, updated_at and expires_at are
        // the database's to decide, and the purge compares against the database clock — so a
        // JVM-side guess would put a different expiry on the client's screen than the one that acts.
        return repository.findOwned(id, tenantId, createdBy)!!.toDomain()
    }

    override suspend fun update(
        id: UUID,
        tenantId: UUID,
        createdBy: UUID,
        payload: String,
        currentStep: Int,
        expectedVersion: Int
    ): RegistrationDraft? {
        val changed = repository.updateIfVersionMatches(
            id = id,
            tenantId = tenantId,
            createdBy = createdBy,
            payload = Json.of(payload),
            currentStep = currentStep,
            expectedVersion = expectedVersion
        )
        if (changed == 0L) return null
        return repository.findOwned(id, tenantId, createdBy)?.toDomain()
    }

    override suspend fun findOwned(id: UUID, tenantId: UUID, createdBy: UUID): RegistrationDraft? =
        repository.findOwned(id, tenantId, createdBy)?.toDomain()

    override fun listOwned(tenantId: UUID, createdBy: UUID): Flow<RegistrationDraft> =
        repository.listOwned(tenantId, createdBy).map { it.toDomain() }

    override suspend fun deleteOwned(id: UUID, tenantId: UUID, createdBy: UUID): Boolean =
        repository.deleteOwned(id, tenantId, createdBy) > 0

    override suspend fun purgeExpired(): Long = repository.purgeExpired()

    private fun RegistrationDraftEntity.toDomain() = RegistrationDraft(
        id = id,
        tenantId = tenantId,
        createdBy = createdBy,
        payload = payload.asString(),
        currentStep = currentStep,
        version = version,
        updatedAt = updatedAt,
        expiresAt = expiresAt
    )
}
