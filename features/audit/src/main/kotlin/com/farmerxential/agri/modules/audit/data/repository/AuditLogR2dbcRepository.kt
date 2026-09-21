package com.farmerxential.agri.modules.audit.data.repository

import com.farmerxential.agri.modules.audit.data.entity.UserActivityLogEntity
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

/**
 * Filtering matches `action_type` and `entity_type`, the columns that carry meaning — not `action`
 * and `resource`, which is what it used to do and why both filters returned nothing.
 *
 * `action` holds the HTTP verb the request arrived as (`POST`, `PATCH`), and `resource` holds the
 * full path (`admin-dashboard/users/{id}/activity`). The interface offered "User Login" and "Users"
 * and compared them for equality against those, so no row ever matched and every filtered view came
 * back empty rather than wrong-looking.
 *
 * COALESCE, not a plain `action_type =`, because the two writers disagree by design. The web filter
 * sets `action_type` and leaves `action` as the verb; the auth paths set `action` to LOGIN/LOGOUT
 * and, on rows written before this change, no `action_type` at all. Falling back is what makes
 * filtering by "Signed in" return the rows the interface labels "Signed in" — and it is the same
 * fallback describeActivity uses to render them, so the filter and the label cannot disagree.
 */
@Repository
interface AuditLogR2dbcRepository : CoroutineCrudRepository<UserActivityLogEntity, UUID> {
    fun findAllByTenantIdOrderByCreatedAtDesc(tenantId: UUID): Flow<UserActivityLogEntity>

    suspend fun deleteAllByTenantId(tenantId: UUID)

    @Query(
        """
        SELECT * FROM user_activity_logs
        WHERE (:userId IS NULL OR user_id = CAST(:userId AS uuid))
          AND (:actionType IS NULL OR COALESCE(action_type, action) = :actionType)
          AND (:entityType IS NULL OR entity_type = :entityType)
        ORDER BY created_at DESC
        LIMIT :limit OFFSET :offset
    """
    )
    fun findAllFiltered(
        userId: String?,
        actionType: String?,
        entityType: String?,
        limit: Int,
        offset: Int
    ): Flow<UserActivityLogEntity>

    @Query(
        """
        SELECT COUNT(*) FROM user_activity_logs
        WHERE (:userId IS NULL OR user_id = CAST(:userId AS uuid))
          AND (:actionType IS NULL OR COALESCE(action_type, action) = :actionType)
          AND (:entityType IS NULL OR entity_type = :entityType)
    """
    )
    suspend fun countAllFiltered(userId: String?, actionType: String?, entityType: String?): Long

    @Query(
        """
        SELECT * FROM user_activity_logs
        WHERE user_id = :userId
        ORDER BY created_at DESC
        LIMIT :limit
    """
    )
    fun findAllByUserIdOrderByCreatedAtDesc(userId: UUID, limit: Int): Flow<UserActivityLogEntity>
}
