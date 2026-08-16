package com.farmerxential.agri.contracts.tenant

/** Mirrors the real Postgres enum type `tenant_type`. */
enum class TenantType {
    PLATFORM,
    GOVERNMENT,
    NGO,
    COMPANY,
    COOPERATIVE
}
