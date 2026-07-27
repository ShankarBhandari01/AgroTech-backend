package com.farmerxential.agri.modules.auth.data.repository

import com.farmerxential.agri.modules.auth.data.entity.UserEntity
import com.farmerxential.agri.modules.auth.dto.AuthUserProjection
import com.farmerxential.agri.modules.auth.dto.CurrentUserProjection
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface UserR2dbcRepository : CoroutineCrudRepository<UserEntity, UUID> {

    fun findAllByTenantId(tenantId: UUID): Flow<UserEntity>

    @Query("SELECT * FROM users WHERE tenant_id = :tenantId AND email = :email")
    suspend fun findByTenantIdAndEmail(tenantId: UUID, email: String): UserEntity?

    @Query(
        """
             SELECT * FROM authenticate_user(:tenantId, :email)
            """
    )
    suspend fun authenticateUser(
        tenantId: UUID,
        email: String
    ): AuthUserProjection?

    @Query("SELECT * FROM get_current_user_profile(:userId)")
    suspend fun getCurrentUserProfile(userId: UUID): CurrentUserProjection?

    @Query(
        "" +
                "SELECT * " +
                "FROM users" +
                " WHERE tenant_id = :tenantId AND phone = :phone"
    )
    suspend fun findByTenantIdAndPhone(tenantId: UUID, phone: String): UserEntity?

    @Query(
        """
        SELECT * FROM users
        WHERE tenant_id = :tenantId
          AND (:status IS NULL OR status = :status)
          AND (
              :search IS NULL
              OR first_name ILIKE CONCAT('%', :search, '%')
              OR last_name ILIKE CONCAT('%', :search, '%')
              OR email ILIKE CONCAT('%', :search, '%')
          )
        ORDER BY created_at DESC, id DESC
        LIMIT :limit OFFSET :offset
    """
    )
    fun findAllByTenantFiltered(
        tenantId: UUID,
        status: String?,
        search: String?,
        limit: Int,
        offset: Int
    ): Flow<UserEntity>

    @Query(
        """
        SELECT COUNT(*) FROM users
        WHERE tenant_id = :tenantId
          AND (:status IS NULL OR status = :status)
          AND (
              :search IS NULL
              OR first_name ILIKE CONCAT('%', :search, '%')
              OR last_name ILIKE CONCAT('%', :search, '%')
              OR email ILIKE CONCAT('%', :search, '%')
          )
    """
    )
    suspend fun countAllByTenantFiltered(tenantId: UUID, status: String?, search: String?): Long

    suspend fun countByTenantId(tenantId: UUID): Long

    suspend fun deleteAllByTenantId(tenantId: UUID)
}
