# Security

## JWT

Tokens are HS256, minted by `JwtTokenProvider` (jjwt) and verified on the way in by Spring
Security's own OAuth2 Resource Server support (`NimbusReactiveJwtDecoder`) — not a hand-rolled
verifier. Claims: `sub` (user id), `iss`, `aud`, `iat`, `nbf`, `exp`, `jti`, plus custom
`tenantId`, `email`, `roles` (list of role names). Both issuer and audience are required on
verification (`JwtDecoderConfig`), so a token minted for a different service/environment sharing
the same signing key is rejected. The signing secret must be at least 32 bytes (256 bits); outside
the `dev` profile it's additionally rejected outright if it equals the literal shipped-in-source
default value (`JwtTokenProvider`'s init block) — `application-uat.yml`/`application-prod.yml` also
drop the `:default` fallback entirely, so the app fails to start without a real `JWT_SECRET`.

The token is accepted from either the `Authorization: Bearer <token>` header or the `accessToken`
httpOnly cookie (`CookieOrHeaderBearerTokenResolver`). Public auth routes (`/auth/login`,
`/auth/register`, `/auth/refresh`) are explicitly exempted from token validation at the resolver
level — otherwise a stale/garbage bearer token from a previous session (or an inherited Postman
collection header) would hard-reject an otherwise-public request before it reaches the controller.

## Authorization

Expressed with `@PreAuthorize` on controller methods (`@EnableReactiveMethodSecurity`), not URL-pattern matching — mirrors the original NestJS app's per-route `@Roles()`/`@UseGuards()` decorators. `RoleEnum.springAuthority` is the single source of truth mapping a role to its Spring-recognized `ROLE_xxx` authority string.

Centralized authorization constants in `Authz.kt` combine role-group gates (`ADMINS`, `STAFF`, `MANAGERS`) and permission gates (`resource:action`) in a single Mono call via `@permissionChecker.check(...)`, avoiding SpEL evaluation errors when combining reactive permission checks with role checks under Spring WebFlux. `AuthzRoleValidator` validates at startup that every role token in `Authz` exists in `RoleEnum`, failing fast on typos.

## Rate limiting

Redis-backed (`RateLimitingWebFilter`, using Redisson's `RRateLimiter` directly — not
resilience4j's in-memory limiter, since an in-memory limiter silently stops enforcing correctly
the moment there's more than one app instance behind a load balancer). Public auth routes
(login/register/refresh) are keyed by client IP with a tight budget; everything else is keyed by
authenticated user id (falling back to IP if unauthenticated). Rejections return `429 Too Many
Requests` with a `Retry-After` header. Defaults (all overridable via env vars):

| Config key | Default |
|---|---|
| `app.rate-limit.auth.limit` | 10 requests |
| `app.rate-limit.auth.window-seconds` | 60 |
| `app.rate-limit.default.limit` | 100 requests |
| `app.rate-limit.default.window-seconds` | 60 |

## Input validation

Jakarta Bean Validation (`spring-boot-starter-validation`) on request DTOs — `@field:NotBlank`,
`@field:Email`, `@field:Size`, `@field:Pattern`, `@field:DecimalMin`/`Max`, `@field:PositiveOrZero`
as appropriate, with `@Valid` on every `@RequestBody` controller parameter. A dedicated
`WebExchangeBindException` handler in `GlobalExceptionHandler` returns `400` with a
field-name → message map, rather than falling through to the generic 500 handler.

## Generic exception handling

`GlobalExceptionHandler`'s catch-all handler logs the full exception server-side but returns only
a fixed, generic message to the client (`"Internal system error — please try again or contact
support"`) — it used to interpolate `ex.message` directly into the response body, a real
information-disclosure gap (stack trace detail, SQL fragments, internal class names).

## Log-injection protection

Client-supplied trace/correlation-id headers (`X-Correlation-ID`, `traceparent`) are fed into MDC
and echoed back as response headers on every request. Both `CorrelationIdWebFilter` and
`TelemetryFilter` validate the value against a safe charset (`^[a-zA-Z0-9._-]{1,128}$`, which
covers both plain UUIDs and W3C traceparent format) via `TraceIdSanitizer` — anything else is
replaced with a freshly generated UUID instead of being trusted, closing a log-injection/log-forgery
vector (CWE-117) where a client could otherwise pollute logs with attacker-controlled content.

## Trace ID propagation

MDC's `traceId` is populated correctly across Reactor's thread hops via
`ContextRegistry.registerThreadLocalAccessor` plus `Hooks.enableAutomaticContextPropagation()`
(called explicitly in `main()` — Spring Boot's own `ReactorAutoConfiguration` did not reliably
enable this automatically) and writing the value into the Reactor `Context` on each request
(`TelemetryFilter`). Without this, MDC — being a plain `ThreadLocal` — would only ever be visible
on the filter's own thread, not on whichever scheduler thread a deeper suspend call resumes on.

## Security headers

Configured explicitly in `SecurityConfig`'s `.headers { }` block:
- `Content-Security-Policy: default-src 'none'; frame-ancestors 'none'` — appropriate since this
  is a pure JSON API serving no HTML/JS/images of its own.
- `Strict-Transport-Security` (1 year, `includeSubDomains`, `preload`) — only actually sent over a
  secure connection, per spec. Requires `server.forward-headers-strategy: framework` in
  `uat`/`prod` (set in those profile YAMLs) so Spring can tell the connection is secure at all when
  sitting behind a TLS-terminating reverse proxy/load balancer.
- `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer` —
  Spring Security defaults, left as-is (not overridden).

## Actuator lockdown

`health` and `info` are public (load balancer health checks need no credentials); every other
actuator endpoint (`metrics`, `prometheus`, `env` where exposed) requires `ADMIN` or `SUPER_ADMIN`,
matched via `EndpointRequest.toAnyEndpoint()` in `SecurityConfig`. `env` is dropped from the
exposed-endpoint list entirely in the `prod` profile (it can leak configured secrets/URLs).

## WebSocket authentication

`/notifications` requires a valid JWT to complete the handshake — checked at the exchange level in
`SecurityConfig` (`pathMatchers("/notifications").authenticated()`), since the connection is
handled by `AppNotificationWebSocketHandler` directly and never passes through a
`@PreAuthorize`-guarded controller method. Broadcasts are additionally filtered to the connecting
session's own tenant (read off the validated JWT's `tenantId` claim), so one tenant never sees
another's prediction-completion notifications.

## Resilience (external API calls)

All 7 external HTTP clients (`fastapi-ml`, `weather-api`, `sentinel2-api`, `chirps-api`,
`soilgrids-api`, `gdo-api`, `nasapower-api`) share a default resilience4j configuration:

| Mechanism | Default config |
|---|---|
| Circuit breaker | sliding window 20, min 10 calls, 50% failure-rate threshold, 30s open-state wait |
| Retry | 3 attempts, 500ms base wait, exponential backoff ×2 |
| Bulkhead | SEMAPHORE type, 20 max concurrent calls |
| Time limiter | 5s timeout |

The `@TimeLimiter` **annotation** does not work on Kotlin suspend functions — it only supports
methods returning `CompletionStage`/`Future`, and a suspend function compiles to a plain
`Object`-returning method with an appended `Continuation` parameter. The timeout is instead applied
**programmatically** per call site via `TimeLimiter.executeSuspendFunction` (the
`resilience4j-kotlin` coroutine-aware extension), reading the same named, YAML-configured
`TimeLimiter` instance. Separately, fallback methods for `@CircuitBreaker`/`@Retry`/`@Bulkhead` must
take **only** `(ex: Throwable)` as a single parameter to be resolvable at all — resilience4j's
reflection-based fallback matcher requires the candidate method's compiled parameter shape to
exactly mirror the original method's own compiled parameters plus a trailing `Throwable`, which for
a suspend original (always ending in a compiler-appended `Continuation`) is structurally
unreachable for any fallback that also needs the original call's real arguments. Fallbacks needing
that context are invoked directly from a `catch` block instead of via `fallbackMethod=`.
