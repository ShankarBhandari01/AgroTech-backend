package com.farmerxential.agri.core.config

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
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter
import reactor.core.publisher.Mono
import java.nio.charset.StandardCharsets
import javax.crypto.spec.SecretKeySpec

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
            // Spring Security 7 types the aud claim as nullable: a token that carries no audience
            // at all now reads as null rather than an empty list. It must fail this check, which is
            // what `== true` gives — not `!= false`.
            if (jwt.audience?.contains(audience) == true) {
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
