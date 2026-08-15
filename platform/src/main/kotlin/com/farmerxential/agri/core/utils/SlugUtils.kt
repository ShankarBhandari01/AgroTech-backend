package com.farmerxential.agri.core.utils

import java.util.Locale

object SlugUtils {
    fun toSlug(input: String): String {
        return input.lowercase(Locale.getDefault())
            .replace(Regex("[^a-z0-9\\s-]"), "")
            .replace(Regex("[\\s-]+"), "-")
            .trim('-')
    }
}
