package com.farmerxential.agri.core.utils

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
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

object DateUtils {
    private val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    fun format(dateTime: LocalDateTime): String {
        return dateTime.format(formatter)
    }
}

data class PageRequest(
    val page: Int = 1,
    val size: Int = 10
) {
    val offset: Int
        get() = (page.coerceAtLeast(1) - 1) * size.coerceAtLeast(1)
}
