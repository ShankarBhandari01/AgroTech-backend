package com.farmerxential.agri.modules.auth.data.repository

import com.farmerxential.agri.modules.auth.data.entity.UserSessionEntity
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface UserSessionR2dbcRepository : CoroutineCrudRepository<UserSessionEntity, UUID> {

    @Query("SELECT * FROM user_sessions WHERE id = :id AND is_revoked = false AND expires_at > now()")
    suspend fun findActiveById(id: UUID): UserSessionEntity?

    @Query("SELECT * FROM user_sessions WHERE user_id = :userId AND is_revoked = false AND expires_at > now()")
    fun findActiveByUserId(userId: UUID): Flow<UserSessionEntity>

    @Query("SELECT * FROM user_sessions WHERE is_revoked = false AND expires_at > now()")
    fun findAllActive(): Flow<UserSessionEntity>

    @Query("UPDATE user_sessions SET is_revoked = true, updated_at = now() WHERE id = :id")
    suspend fun revokeById(id: UUID)

    @Query("UPDATE user_sessions SET is_revoked = true, updated_at = now() WHERE user_id = :userId")
    suspend fun revokeAllForUser(userId: UUID)

    @Query("UPDATE user_sessions SET last_active_at = now(), updated_at = now() WHERE id = :id")
    suspend fun touchLastActive(id: UUID)
}
