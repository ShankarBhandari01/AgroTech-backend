package com.farmerxential.agri.core.utils

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder

object PasswordUtils {
    private val encoder = BCryptPasswordEncoder()

    fun hashPassword(password: String): String {
        // Spring Security 7 annotates encode() as nullable (JSpecify). BCrypt does not return null
        // for a non-null password, and if it ever did, throwing here is the only safe answer — a
        // null that reached the column would be stored as an unusable hash nobody could log in with.
        return encoder.encode(password)!!
    }

    fun verifyPassword(rawPassword: String, hashedPassword: String): Boolean {
        return encoder.matches(rawPassword, hashedPassword)
    }
}
