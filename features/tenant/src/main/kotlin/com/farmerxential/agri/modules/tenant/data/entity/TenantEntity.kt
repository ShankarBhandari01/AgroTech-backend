package com.farmerxential.agri.modules.tenant.data.entity

import com.farmerxential.agri.contracts.tenant.TenantStatus
import com.farmerxential.agri.contracts.tenant.TenantType
import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

/**
 * status/type map to real Postgres enum columns (tenant_status/tenant_type) — bound directly to
 * TenantStatus/TenantType via the EnumCodec registered in R2dbcCustomConversionsConfig, so both
 * reads and CoroutineCrudRepository.save() writes work natively, no manual casting needed.
 */
@Table("tenants")
data class TenantEntity(
    @Id
    val id: UUID? = null,

    @Column("name")
    val name: String,

    @Column("slug")
    val slug: String,

    @Column("code")
    val code: String,

    @Column("status")
    val status: TenantStatus = TenantStatus.ACTIVE,

    @Column("type")
    val type: TenantType = TenantType.COMPANY,

    @Column("email")
    val email: String? = null,

    @Column("location")
    val location: String? = null,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now(),

    @Column("updated_at")
    val updatedAt: LocalDateTime = LocalDateTime.now()
)
