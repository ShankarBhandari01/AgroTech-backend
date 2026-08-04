package com.farmerxential.agri.modules.auth.data.repository

import com.farmerxential.agri.modules.auth.data.entity.UserEntity
import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.auth.dto.AuthUserProjection
import com.farmerxential.agri.modules.auth.dto.CurrentUserProjection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class UserRepositoryAdapter(
    private val repository: UserR2dbcRepository
) : UserRepositoryPort {

    override suspend fun findById(id: UUID): User? = repository.findById(id)?.toDomain()

    override fun findAllByTenantId(tenantId: UUID): Flow<User> = repository.findAllByTenantId(tenantId).map { it.toDomain() }

    override fun findAllById(ids: Collection<UUID>): Flow<User> = repository.findAllById(ids).map { it.toDomain() }

    override suspend fun findByTenantIdAndEmail(tenantId: UUID, email: String): User? =
        repository.findByTenantIdAndEmail(tenantId, email)?.toDomain()

    override suspend fun findByTenantIdAndPhone(tenantId: UUID, phone: String): User? =
        repository.findByTenantIdAndPhone(tenantId, phone)?.toDomain()

    override fun findAllByTenantFiltered(tenantId: UUID, status: String?, role: String?, search: String?, sortBy: String?, minRisk: Double?, createdBy: UUID?, verificationStatus: String?, limit: Int, offset: Int): Flow<User> =
        repository.findAllByTenantFiltered(tenantId, status, role, search, sortBy, minRisk, createdBy, verificationStatus, limit, offset).map { it.toDomain() }

    override suspend fun countAllByTenantFiltered(tenantId: UUID, status: String?, role: String?, search: String?, minRisk: Double?, createdBy: UUID?, verificationStatus: String?): Long =
        repository.countAllByTenantFiltered(tenantId, status, role, search, minRisk, createdBy, verificationStatus)

    override suspend fun countByTenantId(tenantId: UUID): Long = repository.countByTenantId(tenantId)

            override suspend fun getUserStatsCounts(tenantId: UUID): Map<String, Long> =
                repository.getUserStats(tenantId).toList().associate { it.metric to it.cnt }

    override suspend fun save(user: User): User = repository.save(user.toEntity()).toDomain()

    override suspend fun delete(user: User) = repository.delete(user.toEntity())

    override suspend fun deleteAllByTenantId(tenantId: UUID) = repository.deleteAllByTenantId(tenantId)

    override suspend fun authenticateUser(tenantId: UUID, email: String): AuthUserProjection? =
        repository.authenticateUser(tenantId, email)

    override suspend fun getCurrentUserProfile(userId: UUID): CurrentUserProjection? =
        repository.getCurrentUserProfile(userId)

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
