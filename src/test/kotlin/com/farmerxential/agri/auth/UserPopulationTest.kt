package com.farmerxential.agri.auth

import com.farmerxential.agri.modules.auth.domain.model.UserPopulation
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class UserPopulationTest {

    @Test
    fun `farmer role maps to FARMER regardless of other roles`() {
        assertEquals(UserPopulation.FARMER, UserPopulation.fromRoles(listOf("FARMER")))
        assertEquals(UserPopulation.FARMER, UserPopulation.fromRoles(listOf("FARMER", "ADMIN")))
    }

    @Test
    fun `any staff role maps to STAFF`() {
        assertEquals(UserPopulation.STAFF, UserPopulation.fromRoles(listOf("EXTENSION_WORKER")))
        assertEquals(UserPopulation.STAFF, UserPopulation.fromRoles(listOf("OFFICE_USER")))
        assertEquals(UserPopulation.STAFF, UserPopulation.fromRoles(listOf("ADMIN")))
        assertEquals(UserPopulation.STAFF, UserPopulation.fromRoles(listOf("OWNER")))
    }

    @Test
    fun `guest-only or empty maps to null`() {
        assertNull(UserPopulation.fromRoles(listOf("GUEST")))
        assertNull(UserPopulation.fromRoles(emptyList()))
    }

    @Test
    fun `derivation is case-insensitive`() {
        assertEquals(UserPopulation.FARMER, UserPopulation.fromRoles(listOf("farmer")))
        assertEquals(UserPopulation.STAFF, UserPopulation.fromRoles(listOf("admin")))
    }

    @Test
    fun `prefixes are FRM and STF`() {
        assertEquals("FRM", UserPopulation.FARMER.prefix)
        assertEquals("STF", UserPopulation.STAFF.prefix)
    }
}
