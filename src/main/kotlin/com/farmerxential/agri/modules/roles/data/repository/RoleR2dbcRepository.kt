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

    suspend fun deleteAllByTenantId(tenantId: UUID)
}
