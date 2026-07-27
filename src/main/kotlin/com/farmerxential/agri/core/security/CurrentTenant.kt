package com.farmerxential.agri.core.security

import com.farmerxential.agri.shared.constants.DataConstants

/**
 * Resolves the request's tenant (from the X-Tenant header) directly into a String
 * controller-method parameter, instead of repeating @RequestHeader("X-Tenant", ...) on every
 * endpoint. See CurrentTenantArgumentResolver for the resolution logic.
 */
@Target(AnnotationTarget.VALUE_PARAMETER)
@Retention(AnnotationRetention.RUNTIME)
annotation class CurrentTenant(val defaultValue: String = DataConstants.DEFAULT_TENANT_ID)
