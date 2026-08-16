package com.farmerxential.agri.modules.audit.data.repository

import com.farmerxential.agri.modules.audit.data.entity.UserActivityLogEntity
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface AuditLogR2dbcRepository : CoroutineCrudRepository<UserActivityLogEntity, UUID> {
    fun findAllByTenantIdOrderByCreatedAtDesc(tenantId: UUID): Flow<UserActivityLogEntity>

    suspend fun deleteAllByTenantId(tenantId: UUID)

    @Query(
        """
        SELECT * FROM user_activity_logs
        WHERE (:userId IS NULL OR user_id = CAST(:userId AS uuid))
          AND (:action IS NULL OR action = :action)
          AND (:resource IS NULL OR resource = :resource)
        ORDER BY created_at DESC
        LIMIT :limit OFFSET :offset
    """
    )
    fun findAllFiltered(
        userId: String?,
        action: String?,
        resource: String?,
        limit: Int,
        offset: Int
    ): Flow<UserActivityLogEntity>

    @Query(
        """
        SELECT COUNT(*) FROM user_activity_logs
        WHERE (:userId IS NULL OR user_id = CAST(:userId AS uuid))
          AND (:action IS NULL OR action = :action)
          AND (:resource IS NULL OR resource = :resource)
    """
    )
    suspend fun countAllFiltered(userId: String?, action: String?, resource: String?): Long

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
