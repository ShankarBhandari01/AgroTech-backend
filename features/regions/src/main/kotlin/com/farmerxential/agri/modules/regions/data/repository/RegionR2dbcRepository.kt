package com.farmerxential.agri.modules.regions.data.repository

import com.farmerxential.agri.modules.regions.data.entity.RegionEntity
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface RegionR2dbcRepository : CoroutineCrudRepository<RegionEntity, UUID> {

    // One representative region for the tenant's farmers — regions have no tenant_id of their
    // own, so this resolves via whichever region the tenant's farmer profiles are actually in.
    @Query(
        """
        SELECT r.* FROM regions r
        INNER JOIN farmer_profiles fp ON fp.region_id = r.id
        INNER JOIN users u ON u.id = fp.user_id
        WHERE u.tenant_id = :tenantId
        LIMIT 1
        """
    )
    suspend fun findFirstForTenant(tenantId: UUID): RegionEntity?

    // Resolve a region by name (case-insensitive) — used to derive a farm's region from its state,
    // since regions are the 37 Nigerian states/FCT (global, no tenant_id).
    @Query("SELECT * FROM regions WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun findByNameIgnoreCase(name: String): RegionEntity?
}
