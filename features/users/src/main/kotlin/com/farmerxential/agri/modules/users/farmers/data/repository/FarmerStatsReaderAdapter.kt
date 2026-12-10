package com.farmerxential.agri.modules.users.farmers.data.repository

import com.farmerxential.agri.contracts.farmer.FarmerStatsReader
import com.farmerxential.agri.modules.users.domain.port.UserRepositoryPort
import com.farmerxential.agri.modules.users.farmers.domain.port.FarmerRepositoryPort
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class FarmerStatsReaderAdapter(
    private val farmers: FarmerRepositoryPort,
    private val users: UserRepositoryPort,
) : FarmerStatsReader {
    override suspend fun countByTenantId(tenantId: UUID): Long = farmers.countByTenantId(tenantId)

    override suspend fun countHighRiskByTenant(tenantId: UUID, threshold: Double): Long =
        farmers.countHighRiskByTenant(tenantId, threshold)

    override suspend fun countFarmersByCreator(tenantId: UUID): Map<UUID, Long> =
        users.countFarmersByCreator(tenantId)
}
