package com.farmerxential.agri.modules.tenant.domain.usecase

import com.farmerxential.agri.modules.tenant.domain.model.TenantSettings
import com.farmerxential.agri.modules.tenant.dto.request.UpdateTenantSettingsRequest

interface TenantSettingsService {
    suspend fun getSettings(tenantIdStr: String): TenantSettings
    suspend fun updateSettings(tenantIdStr: String, request: UpdateTenantSettingsRequest): TenantSettings
}
