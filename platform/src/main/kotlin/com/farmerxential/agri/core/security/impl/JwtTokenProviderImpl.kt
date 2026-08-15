package com.farmerxential.agri.core.security.impl

import com.farmerxential.agri.core.enums.RoleEnum
import com.farmerxential.agri.core.security.JwtTokenProvider
import io.jsonwebtoken.Claims
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.security.Keys
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.env.Environment
import org.springframework.core.env.Profiles
import org.springframework.stereotype.Component
import java.nio.charset.StandardCharsets
import java.util.Date
import java.util.UUID
import javax.crypto.SecretKey

@Component
class JwtTokenProviderImpl(
    @Value("\${jwt.secret}") secret: String,
    @Value("\${jwt.expirationMs:86400000}") private val jwtExpirationMs: Long,
    @Value("\${jwt.issuer:farmerxential-agri-api}") private val jwtIssuer: String,
    @Value("\${jwt.audience:farmerxential-agri-clients}") private val jwtAudience: String,
    environment: Environment
) : JwtTokenProvider {

    private val key: SecretKey = Keys.hmacShaKeyFor(secret.toByteArray(StandardCharsets.UTF_8))

    init {
        require(secret.toByteArray(StandardCharsets.UTF_8).size >= 32) {
            "jwt.secret must be at least 32 bytes (256 bits) for HS256"
        }
        val isDevOrDefaultProfile = environment.activeProfiles.isEmpty() ||
            environment.acceptsProfiles(Profiles.of("dev"))
        require(isDevOrDefaultProfile || secret != DEFAULT_DEV_SECRET) {
            "jwt.secret must not be the shipped-in-source default value outside the dev profile"
        }
    }

    override fun generateToken(
        userId: String,
        tenantId: String,
        email: String,
        roles: List<RoleEnum>,
        sessionId: String,
        ttlMillis: Long?
    ): String {
        val now = Date()
        // Never longer than the configured maximum: a tenant may shorten their own sessions, but
        // must not be able to mint a token that outlives the platform's own ceiling.
        val effectiveTtl = ttlMillis?.coerceIn(1, jwtExpirationMs) ?: jwtExpirationMs
        val expiryDate = Date(now.time + effectiveTtl)

        return Jwts.builder()
            .subject(userId)
            .issuer(jwtIssuer)
            .audience().add(jwtAudience).and()
            .id(UUID.randomUUID().toString())
            .issuedAt(now)
            .notBefore(now)
            .expiration(expiryDate)
            .claim("tenantId", tenantId)
            .claim("email", email)
            .claim("roles", roles.map { it.name })
            .claim("sessionId", sessionId)
            .signWith(key, Jwts.SIG.HS256)
            .compact()
    }

    override fun getClaimsFromToken(token: String): Claims {
        return Jwts.parser()
            .verifyWith(key)
            .requireIssuer(jwtIssuer)
            .requireAudience(jwtAudience)
            .build()
            .parseSignedClaims(token)
            .payload
    }

    override fun validateToken(token: String): Boolean {
        return try {
            val claims = getClaimsFromToken(token)
            !claims.expiration.before(Date())
        } catch (e: Exception) {
            false
        }
    }

    override fun getUserIdFromToken(token: String): String {
        return getClaimsFromToken(token).subject
    }

    override fun getTenantIdFromToken(token: String): String {
        return getClaimsFromToken(token).get("tenantId", String::class.java) ?: ""
    }

    override fun getSessionIdFromToken(token: String): String {
        return getClaimsFromToken(token).get("sessionId", String::class.java) ?: ""
    }

    @Suppress("UNCHECKED_CAST")
    override fun getRolesFromToken(token: String): List<String> {
        val roles = getClaimsFromToken(token).get("roles", List::class.java) ?: return emptyList()
        return roles as List<String>
    }

    companion object {
        private const val DEFAULT_DEV_SECRET = "super-secret-jwt-key-for-farmerxential-platform-2026-high-security"
    }
}
