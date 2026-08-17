package com.farmerxential.agri.modules.auth.domain.port

import java.util.UUID

/** Allocates the next sequence value for a tenant's reference numbers. */
interface ReferenceCounterPort {
    suspend fun allocateNext(tenantId: UUID, population: String): Long
}
