package com.farmerxential.agri.tenant

import com.farmerxential.agri.modules.tenant.domain.usecase.TenantCodeAllocator
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** The pure shape rules. What [TenantCodeAllocator.allocate] does with a database is in TenantServiceTest. */
class TenantCodeAllocatorTest {

    @Test
    fun `defaultFromSlug uppercases, strips non-alphanumerics, and takes first 4 chars`() {
        assertEquals("FARM", TenantCodeAllocator.defaultFromSlug("farmerxential-org"))
        assertEquals("KADU", TenantCodeAllocator.defaultFromSlug("kaduna-agri"))
    }

    @Test
    fun `defaultFromSlug keeps short slugs as-is`() {
        assertEquals("FX", TenantCodeAllocator.defaultFromSlug("fx"))
    }

    @Test
    fun `isValid enforces 2-6 uppercase alphanumerics with no hyphen`() {
        assertTrue(TenantCodeAllocator.isValid("FX"))
        assertTrue(TenantCodeAllocator.isValid("FARM1"))
        assertFalse(TenantCodeAllocator.isValid("F"))            // too short
        assertFalse(TenantCodeAllocator.isValid("TOOLONG7"))     // too long
        assertFalse(TenantCodeAllocator.isValid("FX-1"))         // hyphen
        assertFalse(TenantCodeAllocator.isValid("fx"))           // lowercase
    }

    @Test
    fun `withSuffix appends the integer to the base`() {
        assertEquals("FARM1", TenantCodeAllocator.withSuffix("FARM", 1))
    }
}
