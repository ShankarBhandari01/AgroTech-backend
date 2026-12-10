package com.farmerxential.agri.modules.audit.domain.port

import com.farmerxential.agri.modules.audit.domain.model.UserActivityLog
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface AuditLogRepositoryPort {
    fun findAllByTenantIdOrderByCreatedAtDesc(tenantId: UUID): Flow<UserActivityLog>
    suspend fun save(log: UserActivityLog): UserActivityLog
    fun findAllFiltered(userId: String?, actionType: String?, entityType: String?, limit: Int, offset: Int): Flow<UserActivityLog>
    suspend fun countAllFiltered(userId: String?, actionType: String?, entityType: String?): Long
    fun findAllByUserIdOrderByCreatedAtDesc(userId: UUID, limit: Int): Flow<UserActivityLog>
    suspend fun deleteAllByTenantId(tenantId: UUID)

    /**
     * The same filtered read, across EVERY organisation rather than the caller's own.
     *
     * A separate method, not a boolean on the one above, so that reading another organisation's
     * trail is a different call with a different name — greppable, and impossible to reach by
     * passing the wrong argument. Who may call it is decided at the controller
     * (Authz.PLATFORM_OWNER); the isolation is lifted here.
     *
     * Returns a List rather than a Flow deliberately. Lifting isolation means switching coroutine
     * context, and a `flow { }` may not emit from a context other than the collector's — doing so
     * throws "Flow invariant is violated" at runtime. The read is one bounded page and the caller
     * materialises it immediately, so there is nothing to stream and no reason to court that.
     */
    suspend fun findAllFilteredAcrossTenants(
        userId: String?,
        actionType: String?,
        entityType: String?,
        limit: Int,
        offset: Int,
    ): List<UserActivityLog>

    suspend fun countAllFilteredAcrossTenants(userId: String?, actionType: String?, entityType: String?): Long
}
