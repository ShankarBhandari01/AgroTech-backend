package com.farmerxential.agri.modules.auth.data.repository

import com.farmerxential.agri.modules.auth.domain.port.ReferenceCounterPort
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class ReferenceCounterAdapter(
    private val counters: ReferenceCounterRepository,
) : ReferenceCounterPort {
    override suspend fun allocateNext(tenantId: UUID, population: String): Long =
        counters.allocateNext(tenantId, population)
}
