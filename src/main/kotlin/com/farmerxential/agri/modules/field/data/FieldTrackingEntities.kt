package com.farmerxential.agri.modules.field.data

import org.springframework.data.annotation.Id
import org.springframework.data.annotation.Transient
import org.springframework.data.domain.Persistable
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.OffsetDateTime
import java.util.UUID

/**
 * An on-duty window. Location is only ever accepted while one of these is open, so the worker
 * holds the off-switch — see V25__field_tracking.sql.
 *
 * id is client-visible and app-assigned, so this follows the Persistable<UUID> pattern already
 * used by UserSessionEntity: without it Spring Data treats a non-null id as an existing row and
 * issues an UPDATE that matches nothing.
 */
@Table("worker_shifts")
data class WorkerShiftEntity(
    // Named shiftId, not id: a Kotlin `val id` generates getId(), which clashes on the JVM with
    // Persistable's own getId(). UserSessionEntity solves it the same way.
    @Id
    @Column("id")
    val shiftId: UUID,

    @Column("tenant_id")
    val tenantId: UUID,

    @Column("user_id")
    val userId: UUID,

    @Column("started_at")
    val startedAt: OffsetDateTime = OffsetDateTime.now(),

    @Column("ended_at")
    val endedAt: OffsetDateTime? = null,

    @Column("point_count")
    val pointCount: Int = 0,

    @Column("distance_m")
    val distanceM: Int = 0,

    /** True when the retention job closed this shift on timeout, not the worker. */
    @Column("auto_closed")
    val autoClosed: Boolean = false,

    @Column("created_at")
    val createdAt: OffsetDateTime = OffsetDateTime.now()
) : Persistable<UUID> {
    @Transient
    var isNewRecord: Boolean = false

    override fun getId(): UUID = shiftId
    override fun isNew(): Boolean = isNewRecord
}
