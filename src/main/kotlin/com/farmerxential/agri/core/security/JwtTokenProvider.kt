package com.farmerxential.agri.core.security

import com.farmerxential.agri.core.enums.RoleEnum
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
class JwtTokenProvider(
    @Value("\${jwt.secret}") secret: String,
    @Value("\${jwt.expirationMs:86400000}") private val jwtExpirationMs: Long,
    @Value("\${jwt.issuer:farmerxential-agri-api}") private val jwtIssuer: String,
    @Value("\${jwt.audience:farmerxential-agri-clients}") private val jwtAudience: String,
    environment: Environment
) {
    // Pinned to HS256 explicitly rather than relying on jjwt's key-length-based algorithm
    // inference (Keys.hmacShaKeyFor picks HS256/384/512 depending on secret length) — that
    // inference must otherwise stay in lockstep with the algorithm the verifying side
    // (JwtDecoderConfig's NimbusReactiveJwtDecoder) is configured to expect, and a JWT_SECRET
    // length change in one place without the other would silently break verification.
    private val key: SecretKey = Keys.hmacShaKeyFor(secret.toByteArray(StandardCharsets.UTF_8))

    init {
        require(secret.toByteArray(StandardCharsets.UTF_8).size >= 32) {
            "jwt.secret must be at least 32 bytes (256 bits) for HS256"
        }
        // application-uat.yml/application-prod.yml already drop the ${JWT_SECRET:default}
        // fallback so those profiles fail to even start without a real JWT_SECRET env var — this
        // is the belt-and-suspenders case where an operator sets JWT_SECRET to that exact
        // shipped-in-source dev value anyway. Only "dev" (or no active profile, i.e. local runs)
        // may use it.
        val isDevOrDefaultProfile = environment.activeProfiles.isEmpty() ||
            environment.acceptsProfiles(Profiles.of("dev"))
        require(isDevOrDefaultProfile || secret != DEFAULT_DEV_SECRET) {
            "jwt.secret must not be the shipped-in-source default value outside the dev profile"
        }
    }

    // Full standard registered claim set (sub/iss/aud/iat/nbf/exp/jti), not just the minimum
    // needed to identify the user — iss/aud let a future multi-audience or multi-issuer setup
    // reject tokens that aren't meant for this API, and jti gives every token a unique,
    // logga­ble/revocable identity distinct from its subject. sessionId identifies WHICH device
    // session this token belongs to (mirrors Nest's JWT payload) — the self-service
    // /auth/sessions endpoints and session-scoped refresh-token rotation both key off this claim
    // rather than the token's own jti, since jti changes on every rotation while sessionId stays
    // fixed for the session's whole lifetime.
    fun generateToken(userId: String, tenantId: String, email: String, roles: List<RoleEnum>, sessionId: String): String {
        val now = Date()
        val expiryDate = Date(now.time + jwtExpirationMs)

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

    // Requiring issuer/audience match means a token minted for a different service (or a
    // different environment sharing the same signing key) is rejected here rather than merely
    // carrying claims nothing checks.
    fun getClaimsFromToken(token: String): Claims {
        return Jwts.parser()
            .verifyWith(key)
            .requireIssuer(jwtIssuer)
            .requireAudience(jwtAudience)
            .build()
            .parseSignedClaims(token)
            .payload
    }

    fun validateToken(token: String): Boolean {
        return try {
            val claims = getClaimsFromToken(token)
            !claims.expiration.before(Date())
        } catch (e: Exception) {
            false
        }
    }

    fun getUserIdFromToken(token: String): String {
        return getClaimsFromToken(token).subject
    }

    fun getTenantIdFromToken(token: String): String {
        return getClaimsFromToken(token).get("tenantId", String::class.java) ?: ""
    }

    fun getSessionIdFromToken(token: String): String {
        return getClaimsFromToken(token).get("sessionId", String::class.java) ?: ""
    }

    @Suppress("UNCHECKED_CAST")
    fun getRolesFromToken(token: String): List<String> {
        val roles = getClaimsFromToken(token).get("roles", List::class.java) ?: return emptyList()
        return roles as List<String>
    }

    companion object {
        private const val DEFAULT_DEV_SECRET = "super-secret-jwt-key-for-farmerxential-platform-2026-high-security"
    }
}
