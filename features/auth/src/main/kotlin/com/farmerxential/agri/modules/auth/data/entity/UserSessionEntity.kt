package com.farmerxential.agri.modules.auth.data.entity

import com.fasterxml.jackson.annotation.JsonIgnore
import org.springframework.data.annotation.Id
import org.springframework.data.annotation.Transient
import org.springframework.data.domain.Persistable
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.OffsetDateTime
import java.util.UUID

/**
 * Maps the `user_sessions` table that already exists in the shared `agrotech` database (created
 * by the NestJS backend's own migrations) — durable, Redis-cold-fallback backing for the
 * self-service multi-device session feature (see DeviceSessionService). id is client-assigned
 * (the app-generated sessionId, not a DB default), so this follows the same Persistable<UUID>
 * pattern already established for FarmerProfileEntity.
 */
@Table("user_sessions")
data class UserSessionEntity(
    @Id
    @Column("id")
    val sessionId: UUID,

    @Column("user_id")
    val userId: UUID,

    @Column("tenant_id")
    val tenantId: UUID,

    @Column("refresh_token_hash")
    val refreshTokenHash: String? = null,

    @Column("ip_address")
    val ipAddress: String? = null,

    @Column("user_agent")
    val userAgent: String? = null,

    @Column("is_revoked")
    val isRevoked: Boolean = false,

    @Column("last_active_at")
    val lastActiveAt: OffsetDateTime = OffsetDateTime.now(),

    @Column("expires_at")
    val expiresAt: OffsetDateTime,

    @Column("created_at")
    val createdAt: OffsetDateTime = OffsetDateTime.now(),

    @Column("updated_at")
    val updatedAt: OffsetDateTime = OffsetDateTime.now()
) : Persistable<UUID> {
    @Transient
    @JsonIgnore
    var isNewRecord: Boolean = false

    @JsonIgnore
    override fun getId(): UUID = sessionId

    @JsonIgnore
    override fun isNew(): Boolean = isNewRecord
}
