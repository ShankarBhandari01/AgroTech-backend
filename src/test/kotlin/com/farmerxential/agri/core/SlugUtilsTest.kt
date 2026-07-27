package com.farmerxential.agri.core

import com.farmerxential.agri.core.utils.SlugUtils
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class SlugUtilsTest {

    @Test
    fun `toSlug converts strings to lower-case hyphenated URL slugs`() {
        assertEquals("adamawa-grain-cooperative", SlugUtils.toSlug("Adamawa Grain Cooperative!"))
        assertEquals("kaduna-farm-association-2026", SlugUtils.toSlug("Kaduna Farm Association 2026"))
    }
}
