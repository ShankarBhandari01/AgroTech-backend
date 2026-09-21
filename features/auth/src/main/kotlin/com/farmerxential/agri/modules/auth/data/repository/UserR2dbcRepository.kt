package com.farmerxential.agri.modules.auth.data.repository

import com.farmerxential.agri.modules.auth.data.entity.UserEntity
import com.farmerxential.agri.modules.auth.dto.AuthUserProjection
import com.farmerxential.agri.modules.auth.dto.CurrentUserProjection
import com.farmerxential.agri.modules.auth.dto.FarmerCountByCreatorProjection
import com.farmerxential.agri.modules.auth.dto.UserStatCountProjection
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

    /**
     * All admin directory stat-card counts in ONE query: the tenant's users are scanned once in a CTE,
     * scalar cards come from COUNT(*) FILTER, and per-role counts (a user may hold several roles) are
     * UNION ALL'd on with their own GROUP BY. 'disabled' is the plain count of deactivated accounts;
     * a pending farmer that's disabled counts in both 'disabled' and 'pendingReview' (it is genuinely both).
     */
    @Query(
        """
        WITH scoped AS (
            SELECT u.id, u.status,
                EXISTS(
                    SELECT 1 FROM user_roles ur JOIN roles r ON r.id = ur.role_id
                    WHERE ur.user_id = u.id AND r.name = 'FARMER'
                ) AS is_farmer,
                fp.verification_status AS vstatus
            FROM users u
            LEFT JOIN farmer_profiles fp ON fp.user_id = u.id
            WHERE u.tenant_id = :tenantId
        )
        SELECT 'total' AS metric, count(*)::bigint AS cnt FROM scoped
        UNION ALL SELECT 'active', count(*) FILTER (WHERE status = 'active') FROM scoped
        UNION ALL SELECT 'disabled', count(*) FILTER (WHERE status = 'disabled') FROM scoped
        UNION ALL SELECT 'pendingReview', count(*) FILTER (WHERE is_farmer AND vstatus = 'PENDING') FROM scoped
        UNION ALL SELECT 'role:' || r.name, count(DISTINCT ur.user_id)
            FROM user_roles ur
            JOIN roles r ON r.id = ur.role_id
            JOIN scoped s ON s.id = ur.user_id
            GROUP BY r.name
    """
    )
    fun getUserStats(tenantId: UUID): Flow<UserStatCountProjection>

    /**
     * How many farmers each person in the tenant registered, in one grouped query.
     *
     * The alternative — a count per worker inside the report's `map` — is the N+1 that use case
     * already carries once for specialties, and this would have grown with the directory too.
     *
     * Filtered to the FARMER role rather than counting every row a person created. Non-admins can
     * only create farmers, so for an extension worker the filter changes nothing; for an admin who
     * also creates staff it is the difference between "farmers registered" and "user rows touched".
     * Rows with no creator (seeded or self-registered) are no one's and are excluded.
     */
    @Query(
        """
        SELECT u.created_by AS created_by, count(*)::bigint AS cnt
        FROM users u
        JOIN user_roles ur ON ur.user_id = u.id
        JOIN roles r ON r.id = ur.role_id AND r.name = 'FARMER'
        WHERE u.tenant_id = :tenantId AND u.created_by IS NOT NULL
        GROUP BY u.created_by
    """
    )
    fun countFarmersByCreator(tenantId: UUID): Flow<FarmerCountByCreatorProjection>

    suspend fun deleteAllByTenantId(tenantId: UUID)

    /**
     * The audience behind a fanned-out notification.
     *
     * `:roles` arrives as a Postgres array so one query covers any number of role names; the
     * `cardinality(...) = 0` arm is what makes an empty array mean "everyone in the tenant"
     * rather than "nobody", which is the convention audienceRoles already uses elsewhere.
     *
     * DISTINCT because user_roles is many-to-many: a user who is both ADMIN and OWNER must appear
     * once, or they get two copies of every notification.
     */
    @Query(
        """
        SELECT DISTINCT u.* FROM users u
        WHERE u.tenant_id = :tenantId
          AND u.status = 'active'
          AND (
                cardinality(:roles) = 0
                OR EXISTS (
                    SELECT 1 FROM user_roles ur
                    JOIN roles r ON r.id = ur.role_id
                    WHERE ur.user_id = u.id AND r.name = ANY(:roles)
                )
              )
        """
    )
    fun findAllByTenantAndRoles(tenantId: UUID, roles: Array<String>): Flow<UserEntity>
}
