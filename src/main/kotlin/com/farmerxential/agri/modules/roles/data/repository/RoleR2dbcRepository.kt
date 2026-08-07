package com.farmerxential.agri.modules.roles.data.repository

import com.farmerxential.agri.modules.roles.data.entity.RoleEntity
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Modifying
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface RoleR2dbcRepository : CoroutineCrudRepository<RoleEntity, UUID> {
    // Tenant-scoped. Roles carry a tenant_id and V28 made (tenant_id, name) the unique key —
    // looking one up by name alone resolved to whichever tenant happened to own that name, which
    // meant assigning "OWNER" inside a new organisation linked it to ANOTHER tenant's role.
    suspend fun findByTenantIdAndName(tenantId: UUID, name: String): RoleEntity?

    @Query("SELECT * FROM roles WHERE tenant_id = :tenantId ORDER BY name")
    fun findAllByTenantId(tenantId: UUID): Flow<RoleEntity>

    @Modifying
    @Query("""
        INSERT INTO roles (tenant_id, name, description)
        SELECT :tenantId, r.name, r.description
          FROM roles r JOIN tenants t ON t.id = r.tenant_id
         WHERE t.type = 'PLATFORM' AND r.name <> 'SUPER_ADMIN'
        ON CONFLICT (tenant_id, name) DO NOTHING
    """)
    suspend fun seedRolesFromPlatformTemplate(tenantId: UUID): Long

    @Modifying
    @Query("""
        INSERT INTO role_permissions (role_id, permission_id)
        SELECT newr.id, rp.permission_id
          FROM roles newr
          JOIN roles tmpl ON tmpl.name = newr.name
          JOIN tenants t ON t.id = tmpl.tenant_id AND t.type = 'PLATFORM'
          JOIN role_permissions rp ON rp.role_id = tmpl.id
         WHERE newr.tenant_id = :tenantId
        ON CONFLICT (role_id, permission_id) DO NOTHING
    """)
    suspend fun seedRolePermissionsFromPlatformTemplate(tenantId: UUID): Long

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
