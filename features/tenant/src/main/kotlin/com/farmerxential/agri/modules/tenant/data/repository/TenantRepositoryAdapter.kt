package com.farmerxential.agri.modules.tenant.data.repository

import com.farmerxential.agri.modules.tenant.data.entity.TenantEntity
import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import com.farmerxential.agri.modules.tenant.domain.port.TenantRepositoryPort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class TenantRepositoryAdapter(
    private val repository: TenantR2dbcRepository
) : TenantRepositoryPort {

    override fun findAll(): Flow<Tenant> = repository.findAll().map { it.toDomain() }

    override suspend fun findById(id: UUID): Tenant? = repository.findById(id)?.toDomain()

    override suspend fun findBySlug(slug: String): Tenant? = repository.findBySlug(slug)?.toDomain()

    override suspend fun findByCode(code: String): Tenant? = repository.findByCode(code)?.toDomain()

    override suspend fun findFirstByType(type: String): Tenant? = repository.findFirstByType(type)?.toDomain()

    override fun findAllFiltered(status: String?, type: String?, search: String?, limit: Int, offset: Int): Flow<Tenant> =
        repository.findAllFiltered(status, type, search, limit, offset).map { it.toDomain() }

    override suspend fun countAllFiltered(status: String?, type: String?, search: String?): Long =
        repository.countAllFiltered(status, type, search)

    override suspend fun insertTenant(
        name: String, slug: String, code: String, status: String, type: String,
        email: String?, location: String?
    ): Tenant = repository.insertTenant(name, slug, code, status, type, email, location).toDomain()

    override suspend fun updateTenantRow(
        id: UUID, name: String, slug: String, status: String, type: String,
        email: String?, location: String?
    ): Tenant? = repository.updateTenantRow(id, name, slug, status, type, email, location)?.toDomain()

    override suspend fun deleteById(id: UUID) = repository.deleteById(id)

    private fun TenantEntity.toDomain() = Tenant(
        id = id, name = name, slug = slug, code = code, status = status, type = type,
        email = email, location = location,
        createdAt = createdAt, updatedAt = updatedAt
    )
}
