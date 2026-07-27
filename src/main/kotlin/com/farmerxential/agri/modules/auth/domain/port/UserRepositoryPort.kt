package com.farmerxential.agri.modules.auth.domain.port

import com.farmerxential.agri.modules.auth.domain.model.User
import com.farmerxential.agri.modules.auth.dto.AuthUserProjection
import com.farmerxential.agri.modules.auth.dto.CurrentUserProjection
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface UserRepositoryPort {
    suspend fun findById(id: UUID): User?
    fun findAllByTenantId(tenantId: UUID): Flow<User>
    fun findAllById(ids: Collection<UUID>): Flow<User>
    suspend fun findByTenantIdAndEmail(tenantId: UUID, email: String): User?
    suspend fun findByTenantIdAndPhone(tenantId: UUID, phone: String): User?
    fun findAllByTenantFiltered(tenantId: UUID, status: String?, search: String?, limit: Int, offset: Int): Flow<User>
    suspend fun countAllByTenantFiltered(tenantId: UUID, status: String?, search: String?): Long
    suspend fun countByTenantId(tenantId: UUID): Long
    suspend fun save(user: User): User
    suspend fun delete(user: User)
    suspend fun deleteAllByTenantId(tenantId: UUID)

    // Raw DB-function projections (authenticate_user / get_current_user_profile) — not User
    // domain objects, kept as passthroughs exactly like the underlying repository.
    suspend fun authenticateUser(tenantId: UUID, email: String): AuthUserProjection?
    suspend fun getCurrentUserProfile(userId: UUID): CurrentUserProjection?
}
