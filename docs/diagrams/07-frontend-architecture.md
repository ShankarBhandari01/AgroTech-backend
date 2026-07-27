# Frontend Architecture — Next.js (agri-ews)

Source: `agri-ews/src/app/api/proxy/[...path]/route.ts`, `src/lib/session.ts`,
`src/lib/auth/session-sync.ts`, `src/app/api/auth/session/refresh/route.ts`,
`src/lib/core/http-client.ts`, `src/lib/core/retry-interceptor.ts`, `src/lib/server/api.ts` — all
read directly (2026-07-26). This diagram documents a genuine architectural split: **client-side
calls are per-tab isolated** (real multi-tab session isolation), while **Server Component data
fetching is necessarily shared-cookie** (a structural limitation of SSR, not an oversight) —
see the note at the bottom for why both exist rather than one replacing the other.

## Client-side call path (per-tab isolated)

```mermaid
flowchart LR
    subgraph "Browser Tab A"
        A1["sessionStorage:\naccessToken"]
        A2["AuthRepository / http-client.ts"]
    end
    subgraph "Browser Tab B (same browser, different tab)"
        B1["sessionStorage:\naccessToken (different value)"]
        B2["AuthRepository / http-client.ts"]
    end
    A2 -->|"Authorization: Bearer <A's token>"| P["/api/proxy/[...path]\n(Route Handler, stateless)"]
    B2 -->|"Authorization: Bearer <B's token>"| P
    P -->|"forwards Authorization header verbatim,\nstrips Cookie header entirely"| K["Kotlin backend\n(real origin, never exposed to browser JS)"]
    K -->|response| P
    P -->|response, strips Set-Cookie| A2
    P -->|response, strips Set-Cookie| B2

    A1 -.-> A2
    B1 -.-> B2
```

`sessionStorage` is scoped per browser tab by spec (unlike `localStorage` or cookies, which are
shared across every tab of the same origin) — this is what makes two tabs holding two different
logged-in users' sessions simultaneously actually work, with zero server-side session state
needed to tell them apart. The proxy Route Handler is a **thin, stateless pass-through**: it never
reads or sets any cookie, never touches `sessionStorage` (impossible anyway — Route Handlers run
server-side), and exists only so the browser's network tab and bundled client JS never see the
real backend origin directly.

## Retry / failure handling (`retry-interceptor.ts`)

```mermaid
flowchart TD
    Req["Outgoing request via http-client.ts"] --> Check{"backendDownUntil\n(module-level, shared\nacross ALL callers) still active?"}
    Check -- yes --> FailFast["Fail immediately —\nno request sent, no retry"]
    Check -- no --> Send["Send request"]
    Send --> Resp{"Response status?"}
    Resp -- "502 (proxy: upstream unreachable)" --> TripCooldown["Set backendDownUntil = now + 15s"]
    TripCooldown --> Fail["Reject — surfaces to caller"]
    Resp -- "other 5xx / network error" --> Backoff["Exponential backoff retry\n(bounded attempt count)"]
    Resp -- "2xx/4xx" --> Return["Return response as-is"]
```

The shared cooldown flag exists specifically so a confirmed-dead backend doesn't get
retry-stormed by every concurrent caller independently running its own full backoff cascade — one
502 trips the flag for everyone for 15 seconds.

## URL construction (`http-client.ts`)

```mermaid
flowchart TD
    U["config.url"] --> Abs{"already absolute\n(http:// or https://)?"}
    Abs -- yes --> Use["new URL(config.url)"]
    Abs -- no --> Base["new URL(config.url, window.location.origin)"]
    U --> Prefixed{"already starts with\nbaseUrl + '/' ?\n(idempotency check)"}
    Prefixed -- yes --> Skip["don't re-prepend baseUrl\n— safe against retry\nre-submitting a processed config"]
    Prefixed -- no --> Prepend["finalUrl = baseUrl + config.url"]
```

Both checks were added to fix a real bug: the WHATWG `URL` constructor's base argument has always
required an absolute URL, which broke once `baseUrl` became the relative `/api/proxy` (previously
it was the real absolute backend origin, which masked the requirement). The idempotency check
fixes a second, compounding bug where retrying an already-prefixed request config re-prepended
`baseUrl` on every attempt, producing `/api/proxy/api/proxy/api/proxy/...`.

## Server Component data fetching (accepted shared-cookie limitation)

```mermaid
flowchart LR
    SC["Server Component\n(runs before any browser JS exists)"] --> API["getServerAuthApi() /\ngetServerDashboardApi()\n(src/lib/server/api.ts)"]
    API --> Cookie["getSession() —\nreads the httpOnly 'session' cookie\n(chunked, JWE-encrypted, src/lib/session.ts)"]
    API --> Direct["fetch() directly against\nNEXT_PUBLIC_API_URL_DEMO\n(absolute backend origin —\nnot proxied, no browser involved)"]
    Cookie --> Direct
```

Server Components execute server-side, before any browser JavaScript runs — they structurally
cannot read `sessionStorage` (a browser-only API). This forces a real trade-off: genuine per-tab
isolation (client-driven, `sessionStorage` + proxy) versus true SSR data fetching (which needs a
credential the server can read *before* rendering, i.e. a cookie). This app keeps **both**,
deliberately, for the two different things they're each good at — client-side interactivity gets
per-tab isolation, Server Component initial-page-load data gets true SSR — rather than forcing a
single mechanism to do both jobs badly.

## Refresh-token security fix (`session/refresh/route.ts`)

```mermaid
sequenceDiagram
    actor Tab
    participant RR as /api/auth/session/refresh Route Handler
    participant Cookie as httpOnly "session_refresh" cookie

    Tab->>RR: POST { refreshToken: <from sessionStorage> }
    alt refreshToken present in body
        RR->>RR: rotate using the CALLER'S own token
        RR-->>Tab: 200 { new tokens }
    else refreshToken missing/empty
        Note over RR,Cookie: REMOVED this session: previously fell back to<br/>getSession()?.refreshToken (the shared cookie).<br/>A tab with an empty sessionStorage token would<br/>silently receive AND STORE another user's live<br/>rotated session — not just read it, adopt it.
        RR-->>Tab: 401 "No refresh token available"
    end
```

This closes a real cross-user identity-hijack path, not just a per-tab-correctness nit: the
original fallback meant any tab that ever lost its own `sessionStorage` refresh token (e.g. a
fresh tab opened via a shared link, or a race during login) would transparently pick up whichever
user's session happened to be sitting in the shared httpOnly cookie — including rotating and
re-storing that user's tokens as if they were its own.

## Cross-tab logout sync (`session-sync.ts`)

Deliberately narrow in scope: it broadcasts only a `login`/`logout` **event** (via
`BroadcastChannel`, with a `localStorage`-event fallback for older browsers) so that logging out in
one tab can prompt every other tab of the same browser to react — it never broadcasts the token
itself. Token values stay strictly per-tab in `sessionStorage`; only the fact that *a* logout
happened is shared.
