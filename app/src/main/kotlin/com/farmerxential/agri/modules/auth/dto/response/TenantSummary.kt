package com.farmerxential.agri.modules.auth.dto.response

import java.util.UUID

data class TenantSummary(val id: UUID, val name: String, val slug: String, val status: String, val type: String)
