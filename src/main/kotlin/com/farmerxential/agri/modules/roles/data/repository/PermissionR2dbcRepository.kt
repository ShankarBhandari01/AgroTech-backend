package com.farmerxential.agri.modules.roles.data.repository

import com.farmerxential.agri.modules.roles.data.entity.PermissionEntity
import com.farmerxential.agri.modules.roles.data.entity.RolePermissionEntity
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Modifying
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface PermissionR2dbcRepository : CoroutineCrudRepository<PermissionEntity, UUID> {
    suspend fun findByName(name: String): PermissionEntity?

    @Query("""
        SELECT p.* FROM permissions p
        INNER JOIN role_permissions rp ON rp.permission_id = p.id
        WHERE rp.role_id = :roleId
    """)
    fun findPermissionsByRoleId(roleId: UUID): Flow<PermissionEntity>
}

@Repository
interface RolePermissionR2dbcRepository : CoroutineCrudRepository<RolePermissionEntity, UUID> {
    suspend fun deleteByRoleIdAndPermissionId(roleId: UUID, permissionId: UUID)

    // Idempotent assign: role_permissions has a composite PK (role_id, permission_id) and the entity
    // has no @Id, so the default save() always INSERTs and a repeat assignment threw a duplicate-key
    // 500. ON CONFLICT DO NOTHING makes re-assigning a no-op.
    @Modifying
    @Query("INSERT INTO role_permissions (role_id, permission_id) VALUES (:roleId, :permissionId) ON CONFLICT DO NOTHING")
    suspend fun insertIfAbsent(roleId: UUID, permissionId: UUID): Long

    // Batch: all (role, permission) links for a set of roles, with the permission name — used to
    // enrich the roles list so the permission matrix shows what's already assigned.
    @Query("""
        SELECT rp.role_id AS role_id, rp.permission_id AS permission_id, p.name AS permission_name
        FROM role_permissions rp
        INNER JOIN permissions p ON p.id = rp.permission_id
        WHERE rp.role_id IN (:roleIds)
    """)
    fun findRolePermissionsByRoleIds(roleIds: Collection<UUID>): Flow<RolePermissionProjection>
}

/** Read projection linking a role to one of its permissions (id + name). */
data class RolePermissionProjection(val roleId: UUID, val permissionId: UUID, val permissionName: String)
