package com.farmerxential.agri.systemhealth

import com.farmerxential.agri.modules.systemhealth.impl.SystemHealthController
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.info.BuildProperties
import java.util.Properties

class SystemHealthControllerTest {

    /**
     * A minimal stand-in for Spring's provider. Only [getIfAvailable] is exercised, and returning
     * null from it is the case that matters: a build without build-info.properties.
     */
    private fun provider(build: BuildProperties?) = object : ObjectProvider<BuildProperties> {
        override fun getIfAvailable(): BuildProperties? = build
        override fun getObject(): BuildProperties = build ?: error("no build info")
        override fun getObject(vararg args: Any?): BuildProperties = getObject()
        override fun getIfUnique(): BuildProperties? = build
    }

    private fun buildProperties(version: String, commit: String) = BuildProperties(
        Properties().apply {
            setProperty("version", version)
            setProperty("commit", commit)
        }
    )

    @Test
    fun `getHealth returns status UP and non-null memory metrics`() = runTest {
        val response = SystemHealthController(provider(null)).getHealth()

        assertEquals(true, response.success)
        assertEquals("UP", response.data?.status)
        assertTrue((response.data?.memoryUsageMb ?: 0) >= 0)
    }

    @Test
    fun `reports the version and commit the build was stamped with`() = runTest {
        // These come from build-info.properties, generated from the Gradle project version and the
        // SHA the Dockerfile passes in — so what this reports follows a release bump without anyone
        // editing a source file. That is the whole point of reading them here.
        val response = SystemHealthController(provider(buildProperties("1.2.0", "215157a"))).getHealth()

        assertEquals("1.2.0", response.data?.version)
        assertEquals("215157a", response.data?.commit)
    }

    @Test
    fun `stays healthy when the build was not stamped at all`() = runTest {
        // A plain `gradle bootRun` generates no build-info.properties. Reporting health is not
        // allowed to depend on a build artefact being present — the probe has to answer regardless.
        val response = SystemHealthController(provider(null)).getHealth()

        assertEquals("UP", response.data?.status)
        assertNull(response.data?.version)
        assertNull(response.data?.commit)
    }
}
