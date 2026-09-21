package com.farmerxential.agri.modules.interventions.domain.usecase.impl

import com.farmerxential.agri.core.cache.TenantScopedCache
import com.farmerxential.agri.core.observability.AuditRecorder
import com.farmerxential.agri.core.observability.auditDiff
import com.farmerxential.agri.core.dto.PagedResponse
import com.farmerxential.agri.core.utils.TenantResolver
import com.farmerxential.agri.modules.interventions.domain.InterventionCaches
import com.farmerxential.agri.modules.interventions.domain.model.Intervention
import com.farmerxential.agri.modules.interventions.domain.model.InterventionFilters
import com.farmerxential.agri.modules.interventions.domain.model.InterventionStatus
import com.farmerxential.agri.modules.interventions.domain.port.InterventionRepositoryPort
import com.farmerxential.agri.modules.interventions.domain.usecase.InterventionService
import com.farmerxential.agri.modules.interventions.dto.request.CreateInterventionRequest
import com.farmerxential.agri.modules.interventions.dto.request.UpdateInterventionRequest
import kotlinx.coroutines.flow.toList
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

@Service
class InterventionServiceImpl(
    private val repository: InterventionRepositoryPort,
    private val tenantResolver: TenantResolver,
    private val cache: TenantScopedCache,
    private val auditRecorder: AuditRecorder
) : InterventionService {

    private val logger = LoggerFactory.getLogger(InterventionServiceImpl::class.java)

    /**
     * Every write goes through here, so the dashboard's cached intervention list is dropped once,
     * in one place, rather than at each of the four call sites that mutate — create, update,
     * changeStatus and assign. A fifth mutation added later gets the eviction by using this instead
     * of the repository directly.
     *
     * Without it the dashboard would keep serving the pre-write list for up to the TTL, which the
     * person who just logged an intervention reads as their work having been lost.
     *
     * The eviction is tenant-scoped and therefore a no-op when nothing has declared a tenant — a
     * background job writing outside a request, say. The TTL is what covers that case; it is a
     * backstop, not the mechanism.
     */
    private suspend fun saveAndEvict(intervention: Intervention): Intervention =
        repository.save(intervention).also { saved ->
            cache.evict(InterventionCaches.DASHBOARD_LIST, InterventionCaches.DASHBOARD_LIST_KEY)
            recordAudit(intervention, saved)
        }

    /**
     * One audit row per mutation, recorded where the record's title and the changed fields are both
     * known. AuditLogWebFilter would otherwise write "PATCH interventions/<uuid>", which cannot say
     * which intervention or what moved.
     *
     * [before] is the intervention as the caller assembled it and [after] is what the repository
     * returned, so a create shows no diff (nothing changed — the row is new) while an update shows
     * only the fields that actually moved. Failure is swallowed: the audit trail is fire-and-forget
     * by contract, and an intervention must not fail to save because its record could not be written.
     */
    private suspend fun recordAudit(before: Intervention, after: Intervention) {
        runCatching {
            auditRecorder.recordChange(
                entityType = "intervention",
                entityLabel = after.title,
                actionType = if (before.id == null) "CREATE" else "UPDATE",
                resourceId = after.id?.toString(),
                changes = auditDiff(
                    before,
                    after,
                    mapOf(
                        "title" to { i: Intervention -> i.title },
                        "status" to { i: Intervention -> i.status.wire },
                        "type" to { i: Intervention -> i.type },
                        "outcome" to { i: Intervention -> i.outcome },
                        "extensionWorkerId" to { i: Intervention -> i.extensionWorkerId?.toString() },
                        "scheduledDate" to { i: Intervention -> i.scheduledDate?.toString() },
                    ),
                ),
            )
        }.onFailure { logger.warn("Failed to record the audit entry for intervention ${after.id}: ${it.message}") }
    }

    override suspend fun list(
        tenantId: String,
        filters: InterventionFilters,
        page: Int,
        limit: Int
    ): PagedResponse<Intervention> {
        val tenant = resolveTenant(tenantId)
        // Clamped, not trusted: `limit=100000` is one request that reads the table and holds a
        // connection from a pool the whole application shares.
        val safeLimit = limit.coerceIn(1, MAX_PAGE_SIZE)
        val safePage = page.coerceAtLeast(1)
        val offset = (safePage - 1) * safeLimit

        return PagedResponse(
            data = repository.findPage(tenant, filters, safeLimit, offset).toList(),
            page = safePage,
            limit = safeLimit,
            total = repository.count(tenant, filters)
        )
    }

    override suspend fun get(tenantId: String, id: UUID): Intervention =
        repository.findById(id, resolveTenant(tenantId))
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Intervention $id not found")

    override suspend fun create(tenantId: String, request: CreateInterventionRequest): Intervention {
        val tenant = resolveTenant(tenantId)
        return saveAndEvict(
            Intervention(
                tenantId = tenant,
                title = request.title,
                regionId = request.regionId,
                extensionWorkerId = request.extensionWorkerId,
                type = request.type,
                status = request.status ?: InterventionStatus.PENDING,
                // Preserves what the dashboard's create has always done. An intervention logged
                // with no date is one somebody has to chase, so it lands on today rather than in
                // the "unscheduled" bucket at the bottom of the list.
                scheduledDate = request.scheduledDate ?: LocalDate.now(),
                notes = request.notes,
                outcome = request.outcome
            )
        )
    }

    override suspend fun update(tenantId: String, id: UUID, request: UpdateInterventionRequest): Intervention {
        val existing = get(tenantId, id)
        if (existing.status.isTerminal) {
            throw ResponseStatusException(
                HttpStatus.CONFLICT,
                "Intervention $id is ${existing.status.wire} and can no longer be edited"
            )
        }
        return saveAndEvict(
            existing.copy(
                title = request.title?.takeIf { it.isNotBlank() } ?: existing.title,
                type = request.type?.takeIf { it.isNotBlank() } ?: existing.type,
                regionId = request.regionId ?: existing.regionId,
                scheduledDate = request.scheduledDate ?: existing.scheduledDate,
                notes = request.notes ?: existing.notes,
                outcome = request.outcome ?: existing.outcome,
                updatedAt = LocalDateTime.now()
            )
        )
    }

    override suspend fun changeStatus(
        tenantId: String,
        id: UUID,
        status: InterventionStatus,
        outcome: String?
    ): Intervention {
        val existing = get(tenantId, id)
        if (!existing.status.canTransitionTo(status)) {
            throw ResponseStatusException(
                HttpStatus.CONFLICT,
                "Cannot move intervention $id from ${existing.status.wire} to ${status.wire}"
            )
        }
        if (existing.status == status && outcome == null) return existing

        logger.info("Intervention {} {} -> {}", id, existing.status.wire, status.wire)
        return saveAndEvict(
            existing.copy(
                status = status,
                outcome = outcome ?: existing.outcome,
                updatedAt = LocalDateTime.now()
            )
        )
    }

    override suspend fun assign(tenantId: String, id: UUID, extensionWorkerId: UUID?): Intervention {
        val existing = get(tenantId, id)
        if (existing.status.isTerminal) {
            throw ResponseStatusException(
                HttpStatus.CONFLICT,
                "Intervention $id is ${existing.status.wire} and can no longer be reassigned"
            )
        }
        return saveAndEvict(existing.copy(extensionWorkerId = extensionWorkerId, updatedAt = LocalDateTime.now()))
    }

    private suspend fun resolveTenant(tenantId: String): UUID =
        tenantResolver.resolve(tenantId)
            ?: throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown tenant: $tenantId")

    private companion object {
        const val MAX_PAGE_SIZE = 200
    }
}
