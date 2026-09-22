package com.farmerxential.agri.contracts.tenant

import java.util.UUID

/**
 * One feature's share of erasing a deleted tenant.
 *
 * [order] is ascending and exists because the cascade is foreign-key ordered, not because the
 * features are ranked — bean discovery order would be arbitrary and would break the delete.
 */
interface TenantPurgeParticipant {
    val order: Int
    suspend fun purge(tenantId: UUID)

    companion object {
        const val ACTIVITY_LOGS = 10
        const val USERS = 20
        const val ROLES = 30
    }
}
