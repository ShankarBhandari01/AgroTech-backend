package com.farmerxential.agri.modules.tenant.dto.request

import com.farmerxential.agri.contracts.tenant.TenantStatus

data class UpdateTenantStatusRequest(
    val status: TenantStatus
)
