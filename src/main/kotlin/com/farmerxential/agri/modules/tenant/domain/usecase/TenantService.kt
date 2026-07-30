package com.farmerxential.agri.modules.tenant.domain.usecase

import com.farmerxential.agri.core.enums.TenantStatus
import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import com.farmerxential.agri.modules.tenant.domain.port.TenantRepositoryPort
import com.farmerxential.agri.modules.tenant.dto.request.CreateTenantRequest
import kotlinx.coroutines.flow.Flow
import org.springframework.stereotype.Service
import java.util.Locale.getDefault
import java.util.UUID

interface TenantService {
    fun getAllTenants(): Flow<Tenant>
    suspend fun createTenant(request: CreateTenantRequest): Tenant
    suspend fun getTenantById(id: UUID): Tenant
}

@Service
class TenantServiceImpl(
    private val tenantRepository: TenantRepositoryPort
) : TenantService {
    override fun getAllTenants(): Flow<Tenant> {
        return tenantRepository.findAll()
    }

    override suspend fun createTenant(request: CreateTenantRequest): Tenant {
        val existing = tenantRepository.findBySlug(request.slug.lowercase(getDefault()))
        if (existing != null) {
            throw IllegalArgumentException("Tenant with slug ${request.slug} already exists")
        }

        return tenantRepository.insertTenant(request.name, request.slug, TenantStatus.ACTIVE.name, request.type.name)
    }

    override suspend fun getTenantById(id: UUID): Tenant {
        return tenantRepository.findById(id)
            ?: throw IllegalArgumentException("Tenant not found with ID: $id")
    }
}
