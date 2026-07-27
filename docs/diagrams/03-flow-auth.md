# Auth Flow — Login, Refresh, Logout, Self-Service Sessions

Source: `modules/auth/controller/AuthController.kt`, `SessionController.kt`,
`service/DeviceSessionService.kt`, `common/security/JwtTokenProvider.kt`, read in full and confirmed
current (2026-07-26).

Two session-tracking abstractions coexist by design, not accident:

- **`SessionService`** — legacy, one Redis slot per **userId**. Backs the admin-wide
  `/admin-dashboard/sessions` view (`AdminSessionController`) and is kept alive purely for that
  consumer.
- **`DeviceSessionService`** — new, one slot per **sessionId**, supports genuine multi-device
  sessions. Backs `/auth/sessions*` (self-service) and `SessionController`'s `/sessions/{userId}`
  (ownership-checked single-session lookup/revoke).

`AuthController.logout()` calls **both** so the old admin view doesn't go stale when a user logs
out via the new flow.

## Login

```mermaid
sequenceDiagram
    actor U as User
    participant AC as AuthController
    participant LU as LoginUseCase
    participant JWT as JwtTokenProvider
    participant DSS as DeviceSessionService
    participant Redis
    participant PG as Postgres (user_sessions)

    U->>AC: POST /auth/login {email, password}
    AC->>LU: execute(request, tenantId, LoginMeta{userAgent, ipAddress})
    LU->>LU: verify credentials (BCrypt), load roles
    LU->>DSS: createSession(sessionId=new UUID, userId, tenantId, userAgent, ipAddress)
    DSS->>Redis: SET user_session:{sessionId} (24h TTL)
    DSS->>Redis: SET refresh_token:{sessionId} = random UUID (7d TTL)
    DSS->>Redis: SADD user_sessions_set:{userId} sessionId
    DSS->>PG: best-effort INSERT user_sessions row (durable fallback, failures logged not thrown)
    LU->>JWT: generateToken(userId, tenantId, email, roles, sessionId)
    JWT-->>LU: signed JWT (claims: sub, iss, aud, jti, tenantId, email, roles[], sessionId)
    LU-->>AC: LoginResponse{token, refreshToken, user}
    AC->>AC: buildAccessTokenCookie(token) — httpOnly, secure, SameSite=Lax, 1d
    AC->>AC: buildRefreshTokenCookie("{sessionId}.{refreshToken}") — httpOnly, secure, 7d
    AC-->>U: 200 {success, data: LoginResponse} + Set-Cookie x2
```

## Refresh (token rotation with grace period)

```mermaid
sequenceDiagram
    actor U as User
    participant AC as AuthController
    participant RTU as RefreshTokenUseCase
    participant DSS as DeviceSessionService
    participant Redis
    participant PG as Postgres (user_sessions)

    U->>AC: POST /auth/refresh (Cookie: refreshToken=sessionId.presentedToken)
    AC->>AC: split cookie on first "." → (sessionId, presentedToken)
    alt cookie missing or malformed
        AC-->>U: 401 Unauthorized
    end
    AC->>RTU: execute(sessionId, presentedToken)
    RTU->>DSS: validateAndRotateRefreshToken(sessionId, presentedToken)
    DSS->>Redis: GET refresh_token:{sessionId}
    alt presented == current
        DSS->>Redis: SET refresh_token:{sessionId} = new rotated token (7d TTL)
        DSS->>Redis: SET refresh_token:{sessionId}:previous = old token (30s grace TTL)
        DSS->>Redis: touch lastActiveAt on session blob
        DSS->>PG: best-effort touch last_active_at
        DSS-->>RTU: rotated token
    else presented == previous (within 30s grace window)
        Note over DSS: handles the double-fire race where a client retries a refresh<br/>whose response it never received
        DSS-->>RTU: current token (no further rotation)
    else Redis cold — fall back to Postgres
        DSS->>PG: findActiveById(sessionId), check not revoked
        alt session valid in Postgres
            DSS->>Redis: SET refresh_token:{sessionId} = new rotated token
            DSS-->>RTU: rotated token
        else
            DSS-->>RTU: null
        end
    end
    alt rotation failed (null)
        RTU-->>AC: throws IllegalArgumentException
        AC-->>U: 401 Unauthorized
    else success
        RTU-->>AC: RefreshTokenResponse{token: new JWT, refreshToken: rotated}
        AC->>AC: re-set both cookies (sessionId unchanged, only tokens rotate)
        AC-->>U: 200 {success, data} + Set-Cookie x2
    end
```

## Logout

```mermaid
sequenceDiagram
    actor U as User
    participant AC as AuthController
    participant DSS as DeviceSessionService
    participant SS as SessionService (legacy)
    participant Redis

    U->>AC: POST /auth/logout (Cookie: refreshToken=sessionId.token)
    AC->>AC: extract sessionId from cookie prefix
    alt sessionId present
        AC->>DSS: revokeSession(sessionId)
        DSS->>Redis: DEL user_session:{sessionId}, refresh_token:{sessionId}, :previous
        DSS->>Redis: SREM user_sessions_set:{userId} sessionId
        AC->>DSS: getUserIdForSession(sessionId)
        DSS-->>AC: userId
        AC->>SS: revokeSession(userId)
        Note over SS: best-effort — keeps the OLD admin-wide<br/>session view in sync, doesn't affect other devices
    end
    AC->>AC: expire both cookies (maxAge=0)
    AC-->>U: 200 {success: true, message: "Logged out successfully"}
```

## Self-service multi-device session management (`/auth/sessions*`)

```mermaid
sequenceDiagram
    actor U as User
    participant AC as AuthController
    participant DSS as DeviceSessionService
    participant Redis

    U->>AC: GET /auth/sessions (JWT required)
    AC->>DSS: getUserSessions(jwt.subject, currentSessionId=jwt claim)
    DSS->>Redis: SMEMBERS user_sessions_set:{userId}
    loop each sessionId
        DSS->>Redis: GET user_session:{sessionId}
        alt blob expired/missing
            DSS->>Redis: SREM (self-heal stale membership)
        end
    end
    DSS-->>AC: List<DeviceSessionInfo> sorted: current-first, then most-recently-active
    AC-->>U: 200 {data: [{sessionId, userAgent, ipAddress, lastActiveAt, isCurrent}, ...]}

    U->>AC: DELETE /auth/sessions/{id}  (revoke ONE other device)
    AC->>DSS: revokeSessionForUser(jwt.subject, id)
    DSS-->>AC: true/false (false if id not in caller's own session set)
    AC-->>U: 200 {data: revoked}

    U->>AC: DELETE /auth/sessions  (revoke ALL other devices)
    AC->>DSS: revokeAllOtherSessions(jwt.subject, currentSessionId)
    Note over DSS: current session is explicitly skipped — caller is not logged out of their own tab
    AC-->>U: 200 {success: true}
```

## Ownership-checked single-session endpoint (`SessionController`, legacy `SessionService`)

```mermaid
flowchart TD
    A["GET or DELETE /sessions/{userId}"] --> B{"caller.userId == targetUserId?"}
    B -- yes --> D[proceed]
    B -- no --> C{"caller has ADMIN or SUPER_ADMIN role?"}
    C -- yes --> D
    C -- no --> E["403 Forbidden — Cannot access another user's session"]
    D --> F["sessionService.getSession / revokeSession(userId)"]
```

> This ownership check (`requireOwnershipOrAdmin`) was added as a fix — the original version of
> `SessionController` had no auth check at all: any request could pass any `userId` and read or
> force-logout that user's legacy session.
