package com.farmerxential.agri.modules.roles.data.repository

import com.farmerxential.agri.modules.roles.data.entity.PermissionEntity
import kotlinx.coroutines.flow.Flow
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
