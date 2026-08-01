package com.farmerxential.agri.modules.roles.data.repository

import com.farmerxential.agri.modules.roles.data.entity.RoleEntity
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface RoleR2dbcRepository : CoroutineCrudRepository<RoleEntity, UUID> {
    suspend fun findByName(name: String): RoleEntity?

    @Query("""
        SELECT r.name FROM roles r
        INNER JOIN user_roles ur ON ur.role_id = r.id
        WHERE ur.user_id = :userId
    """)
    fun findRoleNamesByUserId(userId: UUID): Flow<String>

    // Batch variant used to enrich the paginated admin user list without an N+1 (one IN query for
    // the whole page instead of one query per user).
    @Query("""
        SELECT ur.user_id AS user_id, r.name AS name FROM roles r
        INNER JOIN user_roles ur ON ur.role_id = r.id
        WHERE ur.user_id IN (:userIds)
    """)
    fun findRoleNamesByUserIds(userIds: Collection<UUID>): Flow<UserRoleNameProjection>

    suspend fun deleteAllByTenantId(tenantId: UUID)
}

/** Read projection: which role name belongs to which user (for batch role enrichment). */
data class UserRoleNameProjection(val userId: UUID, val name: String)
