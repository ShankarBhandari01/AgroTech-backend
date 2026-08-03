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
        SELECT u.* FROM users u
        LEFT JOIN farmer_profiles fp ON fp.user_id = u.id
        WHERE u.tenant_id = :tenantId
          AND (:status IS NULL OR u.status = :status)
          AND (:role IS NULL OR EXISTS (
              SELECT 1 FROM user_roles ur JOIN roles r ON r.id = ur.role_id
              WHERE ur.user_id = u.id AND r.name = :role))
          AND (
              :search IS NULL
              OR u.first_name ILIKE CONCAT('%', :search, '%')
              OR u.last_name ILIKE CONCAT('%', :search, '%')
              OR u.email ILIKE CONCAT('%', :search, '%')
          )
          AND (:minRisk IS NULL OR fp.vulnerability_score >= :minRisk)
          AND (:createdBy IS NULL OR u.created_by = :createdBy)
          AND (:verificationStatus IS NULL OR fp.verification_status = :verificationStatus)
        ORDER BY (CASE WHEN :sortBy = 'risk' THEN fp.vulnerability_score END) DESC NULLS LAST, u.created_at DESC, u.id DESC
        LIMIT :limit OFFSET :offset
    """
    )
    fun findAllByTenantFiltered(
        tenantId: UUID,
        status: String?,
        role: String?,
        search: String?,
        sortBy: String?,
        minRisk: Double?,
        createdBy: UUID?,
        verificationStatus: String?,
        limit: Int,
        offset: Int
    ): Flow<UserEntity>

    @Query(
        """
        SELECT COUNT(*) FROM users u
        LEFT JOIN farmer_profiles fp ON fp.user_id = u.id
        WHERE u.tenant_id = :tenantId
          AND (:status IS NULL OR u.status = :status)
          AND (:role IS NULL OR EXISTS (
              SELECT 1 FROM user_roles ur JOIN roles r ON r.id = ur.role_id
              WHERE ur.user_id = u.id AND r.name = :role))
          AND (
              :search IS NULL
              OR u.first_name ILIKE CONCAT('%', :search, '%')
              OR u.last_name ILIKE CONCAT('%', :search, '%')
              OR u.email ILIKE CONCAT('%', :search, '%')
          )
          AND (:minRisk IS NULL OR fp.vulnerability_score >= :minRisk)
          AND (:createdBy IS NULL OR u.created_by = :createdBy)
          AND (:verificationStatus IS NULL OR fp.verification_status = :verificationStatus)
    """
    )
    suspend fun countAllByTenantFiltered(tenantId: UUID, status: String?, role: String?, search: String?, minRisk: Double?, createdBy: UUID?, verificationStatus: String?): Long

    suspend fun countByTenantId(tenantId: UUID): Long

    suspend fun deleteAllByTenantId(tenantId: UUID)
}
