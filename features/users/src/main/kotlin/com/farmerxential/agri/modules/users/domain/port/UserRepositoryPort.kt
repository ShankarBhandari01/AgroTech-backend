package com.farmerxential.agri.modules.users.domain.port

import com.farmerxential.agri.modules.users.domain.model.User
import com.farmerxential.agri.contracts.identity.AuthUserProjection
import com.farmerxential.agri.contracts.identity.CurrentUserProjection
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface UserRepositoryPort {
    suspend fun findById(id: UUID): User?
    fun findAllByTenantId(tenantId: UUID): Flow<User>
    fun findAllById(ids: Collection<UUID>): Flow<User>
    suspend fun findByTenantIdAndEmail(tenantId: UUID, email: String): User?
    suspend fun findByTenantIdAndPhone(tenantId: UUID, phone: String): User?
    fun findAllByTenantFiltered(tenantId: UUID, status: String?, role: String?, search: String?, sortBy: String?, minRisk: Double?, createdBy: UUID?, verificationStatus: String?, limit: Int, offset: Int): Flow<User>
    /** Users in the tenant holding any of [roles]; an empty collection means all of them. */
    fun findAllByTenantAndRoles(tenantId: UUID, roles: Collection<String>): Flow<User>
    suspend fun countAllByTenantFiltered(tenantId: UUID, status: String?, role: String?, search: String?, minRisk: Double?, createdBy: UUID?, verificationStatus: String?): Long
    suspend fun countByTenantId(tenantId: UUID): Long
    /** All directory stat-card counts in one query, keyed by metric ('total','active','disabled','pendingReview','role:<NAME>'). */
    suspend fun getUserStatsCounts(tenantId: UUID): Map<String, Long>

    /** How many farmers each person registered, keyed by creator. Absent means none — never zero. */
    suspend fun countFarmersByCreator(tenantId: UUID): Map<UUID, Long>
    suspend fun save(user: User): User

    /**
     * Writes ONLY the columns that differ between [original] and [updated], scoped to the user's
     * own tenant. Returns the row as it now stands, or [original] untouched (and zero SQL) when
     * nothing changed.
     *
     * [save] rewrites every column from a copy read earlier, so a concurrent edit to a field this
     * caller never touched is silently overwritten with the stale value. Naming only the changed
     * columns removes that whole class of lost update.
     */
    suspend fun saveChanged(original: User, updated: User): User
    suspend fun delete(user: User)
    suspend fun deleteAllByTenantId(tenantId: UUID)

    suspend fun authenticateUser(tenantId: UUID, email: String): AuthUserProjection?
    suspend fun getCurrentUserProfile(userId: UUID): CurrentUserProjection?
}
