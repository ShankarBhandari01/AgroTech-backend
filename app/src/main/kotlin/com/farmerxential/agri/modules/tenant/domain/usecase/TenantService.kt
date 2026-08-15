package com.farmerxential.agri.modules.tenant.domain.usecase

import com.farmerxential.agri.contracts.tenant.TenantStatus
import com.farmerxential.agri.modules.tenant.domain.model.Tenant
import com.farmerxential.agri.modules.tenant.domain.model.TenantCode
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

        val code = resolveTenantCode(request.code, request.slug)
        return tenantRepository.insertTenant(
            request.name, request.slug, code, TenantStatus.ACTIVE.name, request.type.name
        )
    }

    override suspend fun getTenantById(id: UUID): Tenant {
        return tenantRepository.findById(id)
            ?: throw IllegalArgumentException("Tenant not found with ID: $id")
    }

    /**
     * An explicit code must be valid and free; otherwise derive [TenantCode.defaultFromSlug] and append
     * the smallest numeric suffix until it is unique.
     */
    private suspend fun resolveTenantCode(requestedCode: String?, slug: String): String {
        if (requestedCode != null) {
            require(TenantCode.isValid(requestedCode)) { "Invalid tenant code: $requestedCode" }
            if (tenantRepository.findByCode(requestedCode) != null) {
                throw IllegalArgumentException("Tenant code $requestedCode is already in use")
            }
            return requestedCode
        }
        val base = TenantCode.defaultFromSlug(slug)
        if (tenantRepository.findByCode(base) == null) return base
        var n = 1
        while (tenantRepository.findByCode(TenantCode.withSuffix(base, n)) != null) n++
        return TenantCode.withSuffix(base, n)
    }
}
