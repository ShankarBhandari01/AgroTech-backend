package com.farmerxential.agri.modules.users.farmers.data.repository

import com.farmerxential.agri.modules.users.farmers.data.entity.FarmerReviewRequestEntity
import com.farmerxential.agri.modules.users.farmers.dto.response.FarmerReviewRequestRow
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Modifying
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface FarmerReviewRequestR2dbcRepository : CoroutineCrudRepository<FarmerReviewRequestEntity, UUID> {

    /**
     * ON CONFLICT against V52's partial unique index rather than a check-then-insert: a
     * double-submitted registration, or a retried POST, is exactly the interleaving a
     * SELECT-then-INSERT loses. Zero rows means this farmer is already in the queue, which is
     * success — somebody already asked the same question.
     *
     * `id` and the timestamps come from the column defaults. Nothing here needs to name them.
     */
    @Modifying
    @Query(
        """
        INSERT INTO farmer_review_requests (tenant_id, farmer_id, submitted_by, status)
        VALUES (:tenantId, :farmerId, :submittedBy, 'PENDING')
        ON CONFLICT (farmer_id) WHERE status = 'PENDING' DO NOTHING
        """
    )
    suspend fun openIfNoneOpen(tenantId: UUID, farmerId: UUID, submittedBy: UUID?): Long

    /**
     * Closes the open request, if there is one. `AND status = 'PENDING'` is not decoration: it makes
     * a replayed decision a no-op instead of rewriting reviewed_at and losing when the call was
     * actually made, and it is what keeps V52's decision CHECK satisfiable from one statement.
     */
    @Modifying
    @Query(
        """
        UPDATE farmer_review_requests
           SET status = :status,
               rejection_reason = :rejectionReason,
               reviewed_by = :reviewedBy,
               reviewed_at = now(),
               updated_at = now()
         WHERE farmer_id = :farmerId AND status = 'PENDING'
        """
    )
    suspend fun closeOpen(farmerId: UUID, status: String, rejectionReason: String?, reviewedBy: UUID?): Long

    /**
     * The latest request for one farmer — what the notifier reads after a decision commits.
     *
     * `created_at DESC, id` rather than `created_at DESC` alone: a farmer corrected and resubmitted
     * inside the same clock tick would otherwise have two rows the database is free to order either
     * way, and "the latest" would flip between calls.
     */
    @Query(
        """
        SELECT r.id, r.tenant_id, r.farmer_id,
               NULLIF(TRIM(CONCAT_WS(' ', u.first_name, u.last_name)), '') AS farmer_name,
               r.submitted_by, r.status, r.rejection_reason, r.reviewed_by, r.reviewed_at,
               r.created_at, r.updated_at
          FROM farmer_review_requests r
          INNER JOIN users u ON u.id = r.farmer_id
         WHERE r.farmer_id = :farmerId
         ORDER BY r.created_at DESC, r.id
         LIMIT 1
        """
    )
    suspend fun findLatestByFarmer(farmerId: UUID): FarmerReviewRequestRow?

    /**
     * Every review this farmer has been through, newest first.
     *
     * The reason the table exists rather than a status column: a farmer rejected in March and
     * approved in May has two decisions and one status, and the profile is where somebody asks what
     * happened. Bounded because a pathological correction loop should not return unbounded rows to
     * a profile screen.
     *
     * Same `created_at DESC, id` ordering as findLatestByFarmer, so the first row here IS that row —
     * two resubmissions inside one clock tick would otherwise order differently between the two.
     */
    @Query(
        """
        SELECT r.id, r.tenant_id, r.farmer_id,
               NULLIF(TRIM(CONCAT_WS(' ', u.first_name, u.last_name)), '') AS farmer_name,
               r.submitted_by, r.status, r.rejection_reason, r.reviewed_by, r.reviewed_at,
               r.created_at, r.updated_at
          FROM farmer_review_requests r
          INNER JOIN users u ON u.id = r.farmer_id
         WHERE r.farmer_id = :farmerId
         ORDER BY r.created_at DESC, r.id
         LIMIT :limit
        """
    )
    fun findAllByFarmer(farmerId: UUID, limit: Int): Flow<FarmerReviewRequestRow>

    @Query(
        """
        SELECT r.id, r.tenant_id, r.farmer_id,
               NULLIF(TRIM(CONCAT_WS(' ', u.first_name, u.last_name)), '') AS farmer_name,
               r.submitted_by, r.status, r.rejection_reason, r.reviewed_by, r.reviewed_at,
               r.created_at, r.updated_at
          FROM farmer_review_requests r
          INNER JOIN users u ON u.id = r.farmer_id
         WHERE r.submitted_by = :submittedBy
           AND (:status IS NULL OR r.status = :status)
         ORDER BY r.created_at DESC, r.id
         LIMIT :limit OFFSET :offset
        """
    )
    fun findBySubmitter(submittedBy: UUID, status: String?, limit: Int, offset: Int): Flow<FarmerReviewRequestRow>

    @Query(
        """
        SELECT COUNT(*) FROM farmer_review_requests
         WHERE submitted_by = :submittedBy
           AND (:status IS NULL OR status = :status)
        """
    )
    suspend fun countBySubmitter(submittedBy: UUID, status: String?): Long
}
