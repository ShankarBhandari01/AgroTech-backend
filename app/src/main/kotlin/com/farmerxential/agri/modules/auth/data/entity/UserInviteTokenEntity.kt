package com.farmerxential.agri.modules.auth.data.entity

import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.OffsetDateTime
import java.util.UUID

@Table("user_invite_tokens")
data class UserInviteTokenEntity(
    @Id
    val id: UUID = UUID.randomUUID(),
    @Column("tenant_id") val tenantId: UUID,
    @Column("user_id") val userId: UUID,
    @Column("token_hash") val tokenHash: String,
    @Column("purpose") val purpose: String,
    @Column("expires_at") val expiresAt: OffsetDateTime,
    @Column("used_at") val usedAt: OffsetDateTime? = null,
    @Column("created_by") val createdBy: UUID? = null,
    @Column("created_at") val createdAt: OffsetDateTime = OffsetDateTime.now()
)
