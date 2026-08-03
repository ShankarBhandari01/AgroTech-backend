package com.farmerxential.agri.core.security

import com.farmerxential.agri.shared.constants.DataConstants

/**
 * Resolves the request's tenant directly into a String controller-method parameter, instead of
 * repeating @RequestHeader("X-Tenant", ...) on every endpoint. For authenticated requests the tenant
 * comes from the JWT's `tenantId` claim (the header cannot override it); the X-Tenant header is used
 * only for unauthenticated routes with no token yet (login / self-registration). See
 * CurrentTenantArgumentResolver for the full resolution logic and why.
 */
@Target(AnnotationTarget.VALUE_PARAMETER)
@Retention(AnnotationRetention.RUNTIME)
annotation class CurrentTenant(val defaultValue: String = DataConstants.DEFAULT_TENANT_ID)
