package com.farmerxential.agri.contracts.tenant

import java.util.UUID

/**
 * Creates the owner account for an organisation that has just been created.
 *
 * One call rather than a user port plus a role port, because creating the account and granting it
 * OWNER is a single act — a tenant whose owner exists without the role is a tenant nobody can
 * administer. Implemented by the feature that owns the users table.
 */
interface TenantOwnerProvisioner {
    /**
     * @return the new owner's user id.
     * @throws IllegalArgumentException if the email is already registered in this tenant.
     */
    suspend fun provisionOwner(tenantId: UUID, owner: NewTenantOwner): UUID
}
