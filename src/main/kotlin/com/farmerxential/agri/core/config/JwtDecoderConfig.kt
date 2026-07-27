package com.farmerxential.agri.core.config

import com.farmerxential.agri.core.security.JwtRequestExtractor
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.convert.converter.Converter
import org.springframework.security.authentication.AbstractAuthenticationToken
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2Error
import org.springframework.security.oauth2.core.OAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult
import org.springframework.security.oauth2.jose.jws.MacAlgorithm
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtValidators
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder
import org.springframework.security.oauth2.server.resource.authentication.BearerTokenAuthenticationToken
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter
import org.springframework.security.web.server.authentication.ServerAuthenticationConverter
import org.springframework.security.core.Authentication
import org.springframework.stereotype.Component
import org.springframework.web.server.ServerWebExchange
import reactor.core.publisher.Mono
import java.nio.charset.StandardCharsets
import javax.crypto.spec.SecretKeySpec

/**
 * Wires Spring Security's own OAuth2 Resource Server JWT support (NimbusReactiveJwtDecoder) as
 * the token *validator*, in place of a hand-rolled ServerAuthenticationConverter re-implementing
 * signature/expiry/issuer/audience checks Spring Security already does. JwtTokenProvider still
 * mints tokens (jjwt) — the algorithm (HS256) and secret are shared between the two, so what
 * jjwt signs, Nimbus verifies.
 */
@Configuration
class JwtDecoderConfig {

    @Bean
    fun jwtDecoder(
        @Value("\${jwt.secret}") secret: String,
        @Value("\${jwt.issuer:farmerxential-agri-api}") issuer: String,
        @Value("\${jwt.audience:farmerxential-agri-clients}") audience: String
    ): ReactiveJwtDecoder {
        val secretKey = SecretKeySpec(secret.toByteArray(StandardCharsets.UTF_8), "HmacSHA256")
        val decoder = NimbusReactiveJwtDecoder.withSecretKey(secretKey)
            .macAlgorithm(MacAlgorithm.HS256)
            .build()

        val audienceValidator = OAuth2TokenValidator<Jwt> { jwt ->
            if (jwt.audience.contains(audience)) {
                OAuth2TokenValidatorResult.success()
            } else {
                OAuth2TokenValidatorResult.failure(
                    OAuth2Error("invalid_token", "Required audience '$audience' not present", null)
                )
            }
        }

        // JwtValidators.createDefaultWithIssuer already checks exp/nbf/iss; audienceValidator adds aud.
        decoder.setJwtValidator(
            DelegatingOAuth2TokenValidator(JwtValidators.createDefaultWithIssuer(issuer), audienceValidator)
        )

        return decoder
    }

    // Maps the token's "roles" claim to ROLE_-prefixed GrantedAuthoritys (Spring's default reads
    // an OAuth2 "scope"/"scp" claim instead, which this token doesn't carry).
    @Bean
    fun jwtAuthenticationConverter(): Converter<Jwt, Mono<AbstractAuthenticationToken>> {
        val authoritiesConverter = JwtGrantedAuthoritiesConverter().apply {
            setAuthoritiesClaimName("roles")
            setAuthorityPrefix("ROLE_")
        }
        val converter = JwtAuthenticationConverter().apply {
            setJwtGrantedAuthoritiesConverter(authoritiesConverter)
        }
        return ReactiveJwtAuthenticationConverterAdapter(converter)
    }
}

/**
 * Spring's default bearer-token converter only reads the Authorization header. This app also
 * accepts the token from the httpOnly accessToken cookie (set at login), so extraction is
 * delegated to the same JwtRequestExtractor logic used everywhere else the raw token is needed,
 * then wrapped as a BearerTokenAuthenticationToken exactly like the default converter would.
 *
 * Public auth endpoints are skipped entirely here — not just left unauthenticated. Without this,
 * a client that happens to send a stale/expired/garbage Authorization header on a request to
 * e.g. /auth/login (common with tools like Postman that inherit an auth header at the collection
 * level) gets the *whole request* rejected with 401 "invalid_token" by the resource-server layer,
 * before it ever reaches the controller — even though /auth/login itself needs no authentication
 * at all. These routes never need the caller's identity, so any presented token is simply ignored.
 *
 * A small set of routes also accept the token from an `access_token` query parameter, because the
 * browser API that calls them is structurally header-less: a native WebSocket handshake cannot set
 * an Authorization header, and Cesium fetches Sentinel map tiles as plain image URLs. Neither can
 * reach this backend's own cookie either (the frontend's client-side token lives in memory, not in
 * a cookie scoped to this host), so a query param is the only way to carry a credential. This
 * fallback is deliberately restricted to those exact paths — the WebSocket handler routes (root "/"
 * for presence and "/notifications") and the Sentinel tile route (under "/gis/sentinel/tiles/") —
 * every other route still requires the header/cookie, so a token never needs to travel in a URL
 * (URLs end up in access logs/browser history, unlike headers).
 */
@Component
class CookieOrHeaderBearerTokenResolver : ServerAuthenticationConverter {
    override fun convert(exchange: ServerWebExchange): Mono<Authentication> {
        val path = exchange.request.path.value()
        if (PUBLIC_AUTH_PATHS.any { path.endsWith(it) }) {
            return Mono.empty()
        }

        // Routes that can only carry the token as a query param: the notifications WebSocket (native
        // WS can't set an Authorization header) and the Sentinel tile endpoint (Cesium fetches tiles
        // as plain image URLs, also header-less). Everything else must use the header/cookie.
        val isQueryTokenPath = path.isEmpty() || path == "/" || path.endsWith("/notifications") ||
            path.contains("/gis/sentinel/tiles/")
        val token = JwtRequestExtractor.extractToken(exchange)
            ?: if (isQueryTokenPath) exchange.request.queryParams.getFirst("access_token") else null

        return Mono.justOrEmpty(token).map { BearerTokenAuthenticationToken(it) }
    }

    companion object {
        private val PUBLIC_AUTH_PATHS = setOf("/auth/login", "/auth/register", "/auth/refresh", "/auth/logout")
    }
}
