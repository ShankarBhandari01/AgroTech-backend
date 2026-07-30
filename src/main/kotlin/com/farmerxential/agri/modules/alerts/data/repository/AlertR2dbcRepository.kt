package com.farmerxential.agri.modules.alerts.data.repository

import com.farmerxential.agri.modules.alerts.data.entity.AlertEntity
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface AlertR2dbcRepository : CoroutineCrudRepository<AlertEntity, UUID> {

    // Active/acknowledged alerts for a tenant, joined to regions for the display name and ordered
    // most-severe first (critical -> low, then by risk score / recency) — the order the dashboard
    // wants to surface incidents in.
    @Query(
        """
        SELECT a.id, a.region_id, r.name AS region_name, a.level, a.type, a.title, a.description,
               a.affected_farmers, a.affected_hectares, a.crop, a.issued_at, a.expires_at,
               a.status, a.assigned_to, a.risk_score
        FROM alerts a
        LEFT JOIN regions r ON r.id = a.region_id
        WHERE a.tenant_id = :tenantId
          AND a.status IN ('active', 'acknowledged')
        ORDER BY CASE a.level
                     WHEN 'critical' THEN 0
                     WHEN 'high' THEN 1
                     WHEN 'medium' THEN 2
                     ELSE 3
                 END,
                 a.risk_score DESC,
                 a.issued_at DESC
        """
    )
    fun findActiveForTenant(tenantId: UUID): Flow<AlertRegionRow>

    // All alerts (any status) for the tenant, newest first — backs the dashboard's incident-trend
    // chart (bucketed by issued_at + level) and the real active-alert count on the stats endpoint.
    @Query(
        """
        SELECT a.id, a.region_id, r.name AS region_name, a.level, a.type, a.title, a.description,
               a.affected_farmers, a.affected_hectares, a.crop, a.issued_at, a.expires_at,
               a.status, a.assigned_to, a.risk_score
        FROM alerts a
        LEFT JOIN regions r ON r.id = a.region_id
        WHERE a.tenant_id = :tenantId
        ORDER BY a.issued_at DESC
        """
    )
    fun findAllForTenant(tenantId: UUID): Flow<AlertRegionRow>

    @Query(
        """
        SELECT a.id, a.region_id, r.name AS region_name, a.level, a.type, a.title, a.description,
               a.affected_farmers, a.affected_hectares, a.crop, a.issued_at, a.expires_at,
               a.status, a.assigned_to, a.risk_score
        FROM alerts a
        LEFT JOIN regions r ON r.id = a.region_id
        WHERE a.id = :id AND a.tenant_id = :tenantId
        """
    )
    suspend fun findByIdAndTenantId(id: UUID, tenantId: UUID): AlertRegionRow?
}
