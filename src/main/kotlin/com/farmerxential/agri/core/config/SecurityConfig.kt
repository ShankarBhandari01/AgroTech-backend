package com.farmerxential.agri.core.config

import com.farmerxential.agri.core.enums.RoleEnum
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.actuate.autoconfigure.security.reactive.EndpointRequest
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.convert.converter.Converter
import org.springframework.security.authentication.AbstractAuthenticationToken
import org.springframework.security.config.annotation.method.configuration.EnableReactiveMethodSecurity
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity
import org.springframework.security.config.web.server.ServerHttpSecurity
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.web.server.SecurityWebFilterChain
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.reactive.CorsConfigurationSource
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource
import reactor.core.publisher.Mono
import java.time.Duration

/**
 * Authentication is JWT-based and stateless, delegated entirely to Spring Security's own OAuth2
 * Resource Server support (see JwtDecoderConfig for the ReactiveJwtDecoder/authentication
 * converter, and CookieOrHeaderBearerTokenResolver for accepting the token from either the
 * Authorization header or the accessToken cookie). Authorization is expressed with @PreAuthorize
 * on controller methods (@EnableReactiveMethodSecurity) rather than URL-pattern matchers here,
 * since route access rules are naturally per-endpoint in this API (mirrors NestJS's per-route
 * @Roles()/@UseGuards()) — the exchange-level authorizeExchange stays permitAll and just lets
 * requests through to be gated by method security. csrf/httpBasic/formLogin are disabled because
 * nothing here uses cookie-based sessions or Spring's generated-password login; without disabling
 * them Spring Security's reactive defaults would reject requests before they reach the resource
 * server filter.
 */
@Configuration
@EnableWebFluxSecurity
@EnableReactiveMethodSecurity
class SecurityConfig(
    @Value("\${app.cors.allowed-origins:http://localhost:3001}") private val allowedOrigins: String
) {

    @Bean
    fun securityWebFilterChain(
        http: ServerHttpSecurity,
        bearerTokenConverter: CookieOrHeaderBearerTokenResolver,
        jwtAuthenticationConverter: Converter<Jwt, Mono<AbstractAuthenticationToken>>
    ): SecurityWebFilterChain {
        return http
            .csrf { it.disable() }
            .httpBasic { it.disable() }
            .formLogin { it.disable() }
            .cors { }
            .headers { headers ->
                // Pure JSON API — nothing here ever serves HTML/JS/images of its own, so a
                // maximally restrictive CSP costs nothing and closes the door if any endpoint
                // ever accidentally reflected content a browser could render (e.g. an error
                // page). X-Content-Type-Options/X-Frame-Options/Referrer-Policy are already
                // Spring Security defaults; HSTS is set explicitly (rather than relying on the
                // default) so the policy is visible here instead of implicit.
                headers.contentSecurityPolicy { csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'") }
                headers.hsts { hsts -> hsts.maxAge(Duration.ofDays(365)).includeSubdomains(true).preload(true) }
            }
            .authorizeExchange { exchanges ->
                // The WebSocket upgrade request never reaches a @PreAuthorize-guarded controller
                // method (AppNotificationWebSocketHandler.handle isn't invoked through the normal
                // dispatcher/method-security proxy path), so this one route needs its check here
                // instead — require a valid JWT before the handshake completes, closing the door
                // on the previous behavior where any connection (no token at all) was accepted.
                exchanges.pathMatchers("/","/notifications").authenticated()
                // health/info are left public — load balancers/uptime checks hit these with no
                // credentials. Every other actuator endpoint (metrics, prometheus, and env where
                // still exposed outside prod) can reveal internal topology/config and is
                // restricted to admins, same as every other admin-only route in this API.
                exchanges.matchers(EndpointRequest.to("health", "info")).permitAll()
                exchanges.matchers(EndpointRequest.toAnyEndpoint()).hasAnyRole(RoleEnum.ADMIN.name, RoleEnum.SUPER_ADMIN.name)
                exchanges.anyExchange().permitAll()
            }
            .oauth2ResourceServer { oauth2 ->
                oauth2.bearerTokenConverter(bearerTokenConverter)
                oauth2.jwt { jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter) }
            }
            .build()
    }

    @Bean
    fun corsConfigurationSource(): CorsConfigurationSource {
        val config = CorsConfiguration()

        config.allowedOrigins = allowedOrigins.split(",").map { it.trim() }
        config.allowedMethods = listOf("*")
        config.allowedHeaders = listOf("*")
        config.allowCredentials = true

        val source = UrlBasedCorsConfigurationSource()
        source.registerCorsConfiguration("/**", config)

        return source
    }
}
