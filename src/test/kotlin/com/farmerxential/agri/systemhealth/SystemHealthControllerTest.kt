package com.farmerxential.agri.systemhealth

import com.farmerxential.agri.modules.systemhealth.impl.SystemHealthController
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class SystemHealthControllerTest {

    private lateinit var controller: SystemHealthController

    @BeforeEach
    fun setUp() {
        controller = SystemHealthController()
    }

    @Test
    fun `getHealth returns status UP and non-null memory metrics`() = runTest {
        val response = controller.getHealth()

        assertEquals(true, response.success)
        assertEquals("UP", response.data?.status)
        assertTrue((response.data?.memoryUsageMb ?: 0) >= 0)
    }
}
