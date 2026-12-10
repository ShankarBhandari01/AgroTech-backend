package com.farmerxential.agri.modules.users.farmers.data.entity

import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.OffsetDateTime
import java.util.UUID

/**
 * A row of `farmer_review_requests` (V52).
 *
 * OffsetDateTime, not LocalDateTime: the columns are TIMESTAMPTZ, and R2DBC maps those onto
 * OffsetDateTime. The same choice NotificationEntity makes, for the same reason.
 *
 * Never saved through CoroutineCrudRepository.save() — the id is client-assigned, so Spring Data
 * cannot tell an insert from an update by nullness and would issue the wrong one. Writes go through
 * the explicit INSERT/UPDATE on FarmerReviewRequestR2dbcRepository, which is also where the
 * ON CONFLICT that makes a resubmit idempotent lives.
 */
@Table("farmer_review_requests")
data class FarmerReviewRequestEntity(
    @Id
    val id: UUID = UUID.randomUUID(),

    @Column("tenant_id") val tenantId: UUID,
    @Column("farmer_id") val farmerId: UUID,
    @Column("submitted_by") val submittedBy: UUID? = null,
    @Column("status") val status: String,
    @Column("rejection_reason") val rejectionReason: String? = null,
    @Column("reviewed_by") val reviewedBy: UUID? = null,
    @Column("reviewed_at") val reviewedAt: OffsetDateTime? = null,
    @Column("created_at") val createdAt: OffsetDateTime = OffsetDateTime.now(),
    @Column("updated_at") val updatedAt: OffsetDateTime = OffsetDateTime.now()
)
