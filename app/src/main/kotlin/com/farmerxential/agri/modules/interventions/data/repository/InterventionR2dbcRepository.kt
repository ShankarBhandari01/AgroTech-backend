package com.farmerxential.agri.modules.interventions.data.repository

import com.farmerxential.agri.modules.interventions.data.entity.InterventionEntity
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface InterventionR2dbcRepository : CoroutineCrudRepository<InterventionEntity, UUID> {

    // Real interventions rows currently have tenant_id = NULL (never populated by whatever wrote
    // them), so matching on tenant_id alone would return nothing — this also matches via the
    // assigned extension worker's own tenant, which is how the real rows are actually scoped.
    @Query(
        """
        SELECT i.* FROM interventions i
        LEFT JOIN users u ON u.id = i.extension_worker_id
        WHERE i.tenant_id = :tenantId OR u.tenant_id = :tenantId
        ORDER BY i.updated_at DESC
        """
    )
    fun findAllForTenant(tenantId: UUID): Flow<InterventionEntity>
}
