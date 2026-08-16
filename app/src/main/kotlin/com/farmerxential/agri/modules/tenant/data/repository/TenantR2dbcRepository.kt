package com.farmerxential.agri.modules.tenant.data.repository

import com.farmerxential.agri.modules.tenant.data.entity.TenantEntity
import kotlinx.coroutines.flow.Flow
import org.springframework.data.r2dbc.repository.Query
import org.springframework.data.repository.kotlin.CoroutineCrudRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface TenantR2dbcRepository : CoroutineCrudRepository<TenantEntity, UUID> {
    suspend fun findBySlug(slug: String): TenantEntity?

    suspend fun findByCode(code: String): TenantEntity?

    // The registered EnumCodec (see R2dbcCustomConversionsConfig) handles decoding tenant_type
    // when reading a full row, but does not reliably handle encoding an enum value bound as a
    // derived-query WHERE parameter — CAST(:type AS tenant_type) with a plain String sidesteps
    // that entirely, matching the proven pattern already used elsewhere for enum-column writes.
    @Query("SELECT * FROM tenants WHERE type = CAST(:type AS tenant_type) LIMIT 1")
    suspend fun findFirstByType(type: String): TenantEntity?

    @Query(
        """
        SELECT * FROM tenants
        WHERE (:status IS NULL OR status = CAST(:status AS tenant_status))
          AND (:type IS NULL OR type = CAST(:type AS tenant_type))
          AND (
              :search IS NULL
              OR name ILIKE CONCAT('%', :search, '%')
              OR slug ILIKE CONCAT('%', :search, '%')
          )
        ORDER BY created_at DESC
        LIMIT :limit OFFSET :offset
    """
    )
    fun findAllFiltered(
        status: String?,
        type: String?,
        search: String?,
        limit: Int,
        offset: Int
    ): Flow<TenantEntity>

    @Query(
        """
        SELECT COUNT(*) FROM tenants
        WHERE (:status IS NULL OR status = CAST(:status AS tenant_status))
          AND (:type IS NULL OR type = CAST(:type AS tenant_type))
          AND (
              :search IS NULL
              OR name ILIKE CONCAT('%', :search, '%')
              OR slug ILIKE CONCAT('%', :search, '%')
          )
    """
    )
    suspend fun countAllFiltered(status: String?, type: String?, search: String?): Long

    // CoroutineCrudRepository.save() generates a plain INSERT that binds status/type through
    // Spring Data's own enum-to-String conversion, losing the type info EnumCodec needs — Postgres
    // then rejects it ("column is of type tenant_status but expression is of type character
    // varying"), the write-side counterpart of the exact bug already documented on findFirstByType
    // above (confirmed live: this broke both this table's admin-management insert path and the
    // pre-existing simple /tenants create endpoint). The explicit CAST sidesteps it the same way.
    @Query(
        """
        INSERT INTO tenants (name, slug, code, status, type, email, location)
        VALUES (:name, :slug, :code, CAST(:status AS tenant_status), CAST(:type AS tenant_type), :email, :location)
        RETURNING *
    """
    )
    suspend fun insertTenant(
        name: String, slug: String, code: String, status: String, type: String,
        email: String?, location: String?
    ): TenantEntity

    @Query(
        """
        UPDATE tenants
        SET name = :name, slug = :slug, status = CAST(:status AS tenant_status), type = CAST(:type AS tenant_type),
            -- COALESCE, so an update that omits these does not wipe them. The trade-off is that a
            -- field cannot be CLEARED through this path; nothing needs to today, and a dedicated
            -- clear is better than every partial update silently blanking contact details.
            email = COALESCE(:email, email), location = COALESCE(:location, location),
            updated_at = NOW()
        WHERE id = :id
        RETURNING *
    """
    )
    suspend fun updateTenantRow(
        id: UUID, name: String, slug: String, status: String, type: String,
        email: String?, location: String?
    ): TenantEntity?
}
