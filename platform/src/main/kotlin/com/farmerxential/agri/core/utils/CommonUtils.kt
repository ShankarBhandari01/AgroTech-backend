package com.farmerxential.agri.core.utils

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import java.util.Locale

object PasswordUtils {
    private val encoder = BCryptPasswordEncoder()

    fun hashPassword(password: String): String {
        return encoder.encode(password)
    }

    fun verifyPassword(rawPassword: String, hashedPassword: String): Boolean {
        return encoder.matches(rawPassword, hashedPassword)
    }
}

object SlugUtils {
    fun toSlug(input: String): String {
        return input.lowercase(Locale.getDefault())
            .replace(Regex("[^a-z0-9\\s-]"), "")
            .replace(Regex("[\\s-]+"), "-")
            .trim('-')
    }
}
