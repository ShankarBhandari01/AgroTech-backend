package com.farmerxential.agri.tenant

import com.farmerxential.agri.modules.tenant.domain.model.TenantCode
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class TenantCodeTest {

    @Test
    fun `defaultFromSlug uppercases, strips non-alphanumerics, and takes first 4 chars`() {
        assertEquals("FARM", TenantCode.defaultFromSlug("farmerxential-org"))
        assertEquals("KADU", TenantCode.defaultFromSlug("kaduna-agri"))
    }

    @Test
    fun `defaultFromSlug keeps short slugs as-is`() {
        assertEquals("FX", TenantCode.defaultFromSlug("fx"))
    }

    @Test
    fun `isValid enforces 2-6 uppercase alphanumerics with no hyphen`() {
        assertTrue(TenantCode.isValid("FX"))
        assertTrue(TenantCode.isValid("FARM1"))
        assertFalse(TenantCode.isValid("F"))            // too short
        assertFalse(TenantCode.isValid("TOOLONG7"))     // too long
        assertFalse(TenantCode.isValid("FX-1"))         // hyphen
        assertFalse(TenantCode.isValid("fx"))           // lowercase
    }

    @Test
    fun `withSuffix appends the integer to the base`() {
        assertEquals("FARM1", TenantCode.withSuffix("FARM", 1))
    }
}
