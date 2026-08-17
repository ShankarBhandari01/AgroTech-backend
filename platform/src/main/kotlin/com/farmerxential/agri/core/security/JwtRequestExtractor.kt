package com.farmerxential.agri.core.security

import com.farmerxential.agri.shared.constants.HttpConstants
import org.springframework.web.server.ServerWebExchange

object JwtRequestExtractor {
    fun extractToken(exchange: ServerWebExchange): String? {
        val authHeader = exchange.request.headers.getFirst(HttpConstants.AUTHORIZATION_HEADER)
        val cookieToken = exchange.request.cookies.getFirst(HttpConstants.ACCESS_COOKIE_NAME)?.value

        return when {
            authHeader?.startsWith(HttpConstants.BEARER_PREFIX, ignoreCase = true) == true ->
                authHeader.substring(HttpConstants.BEARER_PREFIX.length)
            !cookieToken.isNullOrBlank() -> cookieToken
            else -> null
        }
    }
}
