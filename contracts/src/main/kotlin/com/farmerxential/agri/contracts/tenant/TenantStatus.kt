package com.farmerxential.agri.contracts.tenant

enum class TenantStatus {
    ACTIVE,

    /** Self-registered and awaiting platform-owner approval. Its users cannot log in yet. */
    PENDING,

    /** Approval refused. Distinct from SUSPENDED, which means "was active, then disabled". */
    REJECTED,

    SUSPENDED,
    DELETED;

    /** The only state in which a tenant's users may authenticate. */
    val allowsLogin: Boolean get() = this == ACTIVE
}
