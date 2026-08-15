package com.farmerxential.agri.contracts.tenant

/**
 * The sign-up operation itself, so the controller hosting `POST /auth/tenant-signup` does not have
 * to name a type inside the tenant module. Implemented by the tenant module.
 */
interface TenantSignup {
    suspend fun signup(request: TenantSignupRequest): TenantSignupResponse
}
