package com.farmerxential.agri.modules.users.data.repository

import com.farmerxential.agri.modules.users.data.entity.UserEntity
import com.farmerxential.agri.modules.users.domain.model.User
import com.farmerxential.agri.modules.users.domain.port.UserRepositoryPort
import com.farmerxential.agri.contracts.identity.AuthUserProjection
import com.farmerxential.agri.contracts.identity.CurrentUserProjection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.reactor.awaitSingle
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate
import org.springframework.data.relational.core.query.Criteria.where
import org.springframework.data.relational.core.query.Query
import org.springframework.data.relational.core.query.Update
import org.springframework.stereotype.Component
import java.time.LocalDateTime
import java.util.UUID

@Component
class UserRepositoryAdapter(
    private val repository: UserR2dbcRepository,
    private val template: R2dbcEntityTemplate
) : UserRepositoryPort {

    companion object {
        /**
         * The columns an update may touch, by PROPERTY name — the mapper resolves each to its
         * `@Column`, so the mapping stays in one place (the entity) rather than being restated as
         * string literals here.
         *
         * id, tenantId, createdAt and createdBy are deliberately absent: an update must never move
         * a row into another tenant or rewrite its provenance, and leaving them out makes that
         * impossible rather than merely unusual. updatedAt is absent because it is derived — it is
         * stamped only when something else actually changed, otherwise every no-op edit would
         * count as a change and defeat the point.
         */
        private val MUTABLE_COLUMNS: Map<String, (User) -> Any?> = mapOf(
            "firstName" to { u: User -> u.firstName },
            "lastName" to { u: User -> u.lastName },
            "email" to { u: User -> u.email },
            "phone" to { u: User -> u.phone },
            "address" to { u: User -> u.address },
            "state" to { u: User -> u.state },
            "lga" to { u: User -> u.lga },
            "profilePicture" to { u: User -> u.profilePicture },
            "referenceNo" to { u: User -> u.referenceNo },
            "status" to { u: User -> u.status },
            "passwordHash" to { u: User -> u.passwordHash }
        )
    }

    override suspend fun findById(id: UUID): User? = repository.findById(id)?.toDomain()

    override fun findAllByTenantId(tenantId: UUID): Flow<User> = repository.findAllByTenantId(tenantId).map { it.toDomain() }

    override fun findAllById(ids: Collection<UUID>): Flow<User> = repository.findAllById(ids).map { it.toDomain() }

    override suspend fun findByTenantIdAndEmail(tenantId: UUID, email: String): User? =
        repository.findByTenantIdAndEmail(tenantId, email)?.toDomain()

    override suspend fun findByTenantIdAndPhone(tenantId: UUID, phone: String): User? =
        repository.findByTenantIdAndPhone(tenantId, phone)?.toDomain()

    override fun findAllByTenantFiltered(tenantId: UUID, status: String?, role: String?, search: String?, sortBy: String?, minRisk: Double?, createdBy: UUID?, verificationStatus: String?, limit: Int, offset: Int): Flow<User> =
        repository.findAllByTenantFiltered(tenantId, status, role, search, sortBy, minRisk, createdBy, verificationStatus, limit, offset).map { it.toDomain() }

    override fun findAllByTenantAndRoles(tenantId: UUID, roles: Collection<String>): Flow<User> =
        repository.findAllByTenantAndRoles(tenantId, roles.toTypedArray()).map { it.toDomain() }

    override suspend fun countAllByTenantFiltered(tenantId: UUID, status: String?, role: String?, search: String?, minRisk: Double?, createdBy: UUID?, verificationStatus: String?): Long =
        repository.countAllByTenantFiltered(tenantId, status, role, search, minRisk, createdBy, verificationStatus)

    override suspend fun countByTenantId(tenantId: UUID): Long = repository.countByTenantId(tenantId)

            override suspend fun getUserStatsCounts(tenantId: UUID): Map<String, Long> =
                repository.getUserStats(tenantId).toList().associate { it.metric to it.cnt }

    override suspend fun countFarmersByCreator(tenantId: UUID): Map<UUID, Long> =
        repository.countFarmersByCreator(tenantId).toList().associate { it.createdBy to it.cnt }

    override suspend fun save(user: User): User = repository.save(user.toEntity()).toDomain()

    override suspend fun saveChanged(original: User, updated: User): User {
        // No id yet means there is no row to diff against — that is an insert, not an update.
        val id = original.id ?: return save(updated)

        val changed = MUTABLE_COLUMNS.filter { (_, read) -> read(original) != read(updated) }
        if (changed.isEmpty()) return original

        val now = LocalDateTime.now()
        val update = changed.entries.fold(Update.update("updatedAt", now)) { acc, (property, read) ->
            acc.set(property, read(updated))
        }

        // tenantId is in the WHERE clause, not just the id: an id is a guessable handle, and this is
        // the last point before the write where cross-tenant access can still be refused.
        val rows = template.update(
            Query.query(where("id").`is`(id).and("tenantId").`is`(original.tenantId)),
            update,
            UserEntity::class.java
        ).awaitSingle()

        // Zero rows means the user was deleted (or moved tenant) between the read and this write.
        // Returning the in-memory copy would report a successful save of a row that does not exist.
        if (rows == 0L) throw IllegalStateException("User $id no longer exists in tenant ${original.tenantId}")

        return updated.copy(updatedAt = now)
    }

    override suspend fun delete(user: User) = repository.delete(user.toEntity())

    override suspend fun deleteAllByTenantId(tenantId: UUID) = repository.deleteAllByTenantId(tenantId)

    override suspend fun authenticateUser(tenantId: UUID, email: String): AuthUserProjection? =
        repository.authenticateUser(tenantId, email)

    override suspend fun getCurrentUserProfile(userId: UUID): CurrentUserProjection? =
        repository.getCurrentUserProfile(userId)?.let {
            CurrentUserProjection(
                userId = it.userId,
                email = it.email,
                firstName = it.firstName,
                lastName = it.lastName,
                phone = it.phone,
                status = it.status,
                referenceNo = it.referenceNo,
                tenant = it.tenant?.asString(),
                roles = it.roles.asString(),
                extensionWorker = it.extensionWorker?.asString(),
                farmer = it.farmer?.asString(),
                officeProfile = it.officeProfile?.asString(),
            )
        }

    private fun UserEntity.toDomain() = User(
        id = id, tenantId = tenantId, firstName = firstName, lastName = lastName, email = email, phone = phone,
        address = address, state = state, lga = lga, profilePicture = profilePicture, referenceNo = referenceNo,
        status = status,
        passwordHash = passwordHash, createdBy = createdBy, createdAt = createdAt, updatedAt = updatedAt
    )

    private fun User.toEntity() = UserEntity(
        id = id, tenantId = tenantId, firstName = firstName, lastName = lastName, email = email, phone = phone,
        address = address, state = state, lga = lga, profilePicture = profilePicture, referenceNo = referenceNo,
        status = status,
        passwordHash = passwordHash, createdBy = createdBy, createdAt = createdAt, updatedAt = updatedAt
    )
}
