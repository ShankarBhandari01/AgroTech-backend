# Frontend (agri-ews)

The companion Next.js (App Router) frontend lives in a separate repository (`agri-ews`). This is a
short companion doc — see the Kotlin backend docs for the actual API surface it consumes.

## Server-side proxy architecture

Every client-side call to the backend goes through a single generic catch-all Route Handler,
`src/app/api/proxy/[...path]/route.ts`, instead of the browser calling the Kotlin backend's own
origin directly. The browser's network tab only ever sees same-origin `/api/proxy/*` requests —
the real backend URL is never bundled into client JS. The proxy is a stateless pass-through: it
relays the `Authorization` and `X-Tenant` headers straight through, strips hop-by-hop headers
(`Cookie` on the way in, `Set-Cookie` on the way out — this proxy never touches cookies at all),
and forwards the method/body/query string unchanged.

## Per-tab session isolation

Two different browser tabs (same browser, same machine) can be logged in as two different users
simultaneously. This works because the session token lives in **`sessionStorage`**, not a cookie —
`sessionStorage` is genuinely scoped per tab (a new tab starts with an empty `sessionStorage`, even
same-origin), whereas cookies and `localStorage` are both shared across every tab of the same
origin. `AuthRepository` (`src/lib/repositories/auth-repository.ts`) is the single place tokens are
read/written; client code reads the current tab's token from there and attaches it as
`Authorization: Bearer <token>` on every request to the local proxy.

**The one structural limitation:** Next.js Server Components execute on the server *before* any
browser JavaScript runs — they have no access to `sessionStorage` at all, so they cannot know
which tab is asking. A handful of dashboard sections (the ones rendered as genuine Server
Components rather than client-fetched) still read a shared httpOnly cookie as a fallback, and are
therefore **not** genuinely per-tab-isolated. Converting those to client-fetched sections (with
proper loading states) is a separate, larger UI change than the auth/proxy architecture itself.

## Token flow

1. `POST /api/auth/login` (Route Handler) calls the Kotlin backend's `/auth/login` server-side,
   and returns `{accessToken, refreshToken}` in the JSON response body (not only via cookie).
2. The client stores both in `sessionStorage` via `AuthRepository`.
3. Every subsequent request attaches the tab's access token and goes through `/api/proxy/*`.
4. On a `401`, the client sends its own tab's refresh token to `/api/auth/session/refresh`, which
   reconstructs the cookie format the Kotlin backend actually expects for its refresh endpoint and
   returns the rotated `{accessToken, refreshToken}` pair for the client to re-store.
5. `POST /api/auth/logout` forwards the tab's refresh token so the backend can actually revoke that
   specific session server-side.

## Where things live

| Concern | Location |
|---|---|
| Backend proxy | `src/app/api/proxy/[...path]/route.ts` |
| Auth Route Handlers | `src/app/api/auth/{login,logout}/route.ts`, `src/app/api/auth/session/refresh/route.ts` |
| Token storage | `src/lib/repositories/auth-repository.ts` |
| API service layer | `src/lib/services/` (`auth-api.service.ts`, `dashboard-api.service.ts`, `farmers-api.service.ts`, shared HTTP client in `index.ts`) |
| Logo assets | `public/logo-icon.svg`, `public/logo-full.svg` (hand-authored SVG — tightly cropped so the wordmark stays legible at the small sizes `BrandLogo.tsx` renders it at; replaced earlier padded PNGs where 80%+ of the canvas was empty margin) |
