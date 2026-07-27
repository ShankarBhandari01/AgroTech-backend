package com.farmerxential.agri.core.enums

/** Mirrors the real Postgres enum type `tenant_status`. */
enum class TenantStatus {
    ACTIVE,
    SUSPENDED,
    DELETED
}

/** Mirrors the real Postgres enum type `tenant_type`. */
enum class TenantType {
    PLATFORM,
    GOVERNMENT,
    NGO,
    COMPANY,
    COOPERATIVE
}
