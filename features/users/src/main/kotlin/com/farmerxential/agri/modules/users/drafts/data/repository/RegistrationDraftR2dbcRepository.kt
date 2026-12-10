package com.farmerxential.agri.modules.users.drafts.data.repository

import com.farmerxential.agri.modules.users.drafts.data.entity.RegistrationDraftEntity
import io.r2dbc.postgresql.codec.Json
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Modifying
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface RegistrationDraftR2dbcRepository : CoroutineCrudRepository<RegistrationDraftEntity, UUID> {

    /**
     * An explicit INSERT rather than `save()`: the id is assigned in Kotlin, and Spring Data reads a
     * non-null @Id as "this is an update", which would silently write nothing.
     *
     * expires_at is computed by Postgres, not by the JVM — the purge compares against the database
     * clock, so the two must be the same clock.
     */
    @Modifying
    @Query(
        """
        INSERT INTO registration_drafts (id, tenant_id, created_by, payload, current_step, expires_at)
        VALUES (:id, :tenantId, :createdBy, :payload, :currentStep, now() + interval '30 days')
        """
    )
    suspend fun insert(
        id: UUID,
        tenantId: UUID,
        createdBy: UUID,
        payload: Json,
        currentStep: Int
    ): Long

    /**
     * The compare-and-set. Zero rows means one of: stale version, not this user's, or gone — all of
     * which the caller must distinguish from a successful save, and none of which may quietly
     * overwrite a newer copy.
     */
    @Modifying
    @Query(
        """
        UPDATE registration_drafts
           SET payload = :payload, current_step = :currentStep,
               version = version + 1, updated_at = now(),
               expires_at = now() + interval '30 days'
         WHERE id = :id AND tenant_id = :tenantId AND created_by = :createdBy
           AND version = :expectedVersion
        """
    )
    suspend fun updateIfVersionMatches(
        id: UUID,
        tenantId: UUID,
        createdBy: UUID,
        payload: Json,
        currentStep: Int,
        expectedVersion: Int
    ): Long

    @Query(
        """
        SELECT * FROM registration_drafts
         WHERE id = :id AND tenant_id = :tenantId AND created_by = :createdBy
        """
    )
    suspend fun findOwned(id: UUID, tenantId: UUID, createdBy: UUID): RegistrationDraftEntity?

    @Query(
        """
        SELECT * FROM registration_drafts
         WHERE tenant_id = :tenantId AND created_by = :createdBy
         ORDER BY updated_at DESC, id
        """
    )
    fun listOwned(tenantId: UUID, createdBy: UUID): Flow<RegistrationDraftEntity>

    @Modifying
    @Query("DELETE FROM registration_drafts WHERE id = :id AND tenant_id = :tenantId AND created_by = :createdBy")
    suspend fun deleteOwned(id: UUID, tenantId: UUID, createdBy: UUID): Long

    @Modifying
    @Query("DELETE FROM registration_drafts WHERE expires_at < now()")
    suspend fun purgeExpired(): Long
}
