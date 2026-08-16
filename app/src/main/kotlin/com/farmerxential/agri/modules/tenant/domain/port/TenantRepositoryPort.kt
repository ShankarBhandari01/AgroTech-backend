package com.farmerxential.agri.modules.tenant.domain.port

import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import kotlinx.coroutines.flow.Flow
import java.util.UUID

interface TenantRepositoryPort {
    fun findAll(): Flow<Tenant>
    suspend fun findById(id: UUID): Tenant?
    suspend fun findBySlug(slug: String): Tenant?
    suspend fun findByCode(code: String): Tenant?
    suspend fun findFirstByType(type: String): Tenant?
    fun findAllFiltered(status: String?, type: String?, search: String?, limit: Int, offset: Int): Flow<Tenant>
    suspend fun countAllFiltered(status: String?, type: String?, search: String?): Long
    suspend fun insertTenant(name: String, slug: String, code: String, status: String, type: String, email: String? = null, location: String? = null): Tenant
    suspend fun updateTenantRow(id: UUID, name: String, slug: String, status: String, type: String, email: String? = null, location: String? = null): Tenant?
    suspend fun deleteById(id: UUID)
}
