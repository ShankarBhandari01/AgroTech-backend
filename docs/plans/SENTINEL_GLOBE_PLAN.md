# Sentinel-2 Interactive Globe — Design Plan

Status: **DRAFT / PLANNING** (no implementation yet). Owner: platform. Last updated: 2026-07-27.

Goal: a whole-earth, interactive 3D globe in the frontend that renders **Sentinel-2 satellite
imagery** (true-color + vegetation indices) as map layers, fetched in realtime per viewport, with
the Kotlin backend acting as the secure tile proxy / auth broker / cache in front of Sentinel Hub.

## Locked decisions

| Decision | Choice | Why |
|---|---|---|
| Globe engine (frontend) | **CesiumJS + Resium** | True interactive 3D globe; native XYZ/WMTS raster imagery layers; time-dynamic clock for date scrubbing. |
| Tile source | **Sentinel Hub OGC / Process API, proxied by Kotlin** | Least to build; Sentinel Hub does raster→tile rendering; reuses the `external.sentinel.*` creds already wired. TiTiler/COG is the later fallback if processing-unit cost bites. |
| Doc location | this file (`docs/plans/SENTINEL_GLOBE_PLAN.md`) | lives with the backend that owns the proxy. |

## The core principle: tiles, not GeoTIFFs

A browser globe never downloads raw GeoTIFFs (a single Sentinel-2 scene is 100s of MB; there are
millions worldwide). Cesium requests **256×256 raster tiles** `{z}/{x}/{y}.png` on demand for the
current viewport, and the server renders scene→tile just-in-time. "Realtime" = tiles fetched live
as the user pans/zooms; imagery freshness is a `date` parameter. So the pipeline is:

```
Sentinel-2 (Sentinel Hub) ── Process API per tile ──▶ Kotlin tile proxy ──▶ XYZ PNG tiles ──▶ Cesium globe
                                     (server-held OAuth token + evalscript + cache)
```

## Current state (verified, with references)

- **Kotlin Sentinel scaffold exists but is single-pixel and unwired.**
  `infra/gis/EarthObservationClients.kt` → `EarthObservationService.fetchSentinel2VegetationIndices`
  does a real Sentinel Hub OAuth token + Process API round-trip with a correct NDVI evalscript
  (`SENTINEL_NDVI_EVALSCRIPT`), but requests a **1×1** output, **discards the returned GeoTIFF
  without parsing** (see the comment ~line 158), and has **zero callers**. resilience4j instances
  `sentinel2-api` are already configured in `application.yml`.
- **Config already present:** `external.sentinel.token-url | process-url | client-id | client-secret`
  (`application.yml` ~lines 108–112) — currently empty.
- **Frontend maps are Leaflet-only** (`leaflet` + `react-leaflet`), used by
  `src/app/dashboard/map/components/NigeriaRiskMap.tsx` (2D, SSR-disabled via `next/dynamic`). No
  globe engine yet.
- **37 regions seeded** (`V7__seed_nigeria_regions.sql`) — usable as globe overlays/markers.
- **ML/analyzer path is separate** (`FastApiMlClient` + `PredictionQueueConsumer`) — see
  `SENTINEL_INTEGRATION_PLAN` notes below; visualization tiles and ML features are two different
  concerns and must not be conflated.

## Backend design — Sentinel tile proxy (Kotlin)

### Endpoint
```
GET /gis/sentinel/tiles/{z}/{x}/{y}.png?layer=<truecolor|ndvi|ndwi|falsecolor>&date=<YYYY-MM|YYYY-MM-DD>
→ 200 image/png (256×256), or 204/transparent tile when no data (ocean/cloud/out-of-coverage)
```
- Compute the tile's bounding box in Web Mercator (EPSG:3857) from `z/x/y` (standard slippy-map
  math), then call Sentinel Hub **Process API** with `output 256×256`, `format image/png`, the
  layer's evalscript, `dataFilter.maxCloudCoverage`, and `mosaickingOrder=mostRecent|leastCC`.
- This directly extends the existing Process API usage in `EarthObservationService` — same auth,
  same request skeleton, but bbox-from-tile + 256×256 PNG + colormap evalscript instead of 1×1.

### Evalscripts (one per layer)
- `truecolor` — bands B04/B03/B02 with a gain factor.
- `ndvi` — reuse `SENTINEL_NDVI_EVALSCRIPT`, add a green→red **color ramp** (`ColorMapVisualizer`).
- `ndwi` — B03/B08 water index with ramp.
- `falsecolor` — B08/B04/B03 (vegetation pops red).

### Token caching (required)
Sentinel Hub OAuth tokens last ~1h; **do not re-auth per tile**. Cache the `access_token` with its
`expires_in` and refresh only near expiry (single-flight to avoid refresh storms). Today's code
tokens every call — fine for one pixel, fatal for a tiled globe.

### Tile caching (required — this is a cost/perf gate)
Sentinel Hub bills **processing units per tile**; a globe fans out to thousands of tiles. Tiles are
**immutable per `z/x/y/layer/date`**, so cache hard:
- v1: Postgres `sentinel_tile_cache(z,y,x,layer,date,png bytea,created_at)` (mirrors the
  `weather_snapshots` caching pattern), or local disk / object storage.
- v2: front with a CDN + long `Cache-Control: public, max-age=...` (safe because immutable per date).
- Set a **min-zoom floor** (Sentinel-2 is 10 m/px → meaningful ~z8–z15); below the floor show a
  base map or a precomputed low-res mosaic instead of fanning out over the whole planet at z0–z6.

### Securing the tile endpoint
Cesium requests tiles as plain image URLs (no `Authorization` header possible), so mirror the
pattern already used for WebSockets (`CookieOrHeaderBearerTokenResolver` accepts `?access_token=`):
either a short-lived signed tile-URL token, or allow the JWT as a query param **scoped to this one
route**. Never expose the Sentinel Hub client secret to the browser — that's the whole point of the
proxy. Rate-limit per user to bound processing-unit spend.

### Config / infra
- Populate `external.sentinel.*` (token-url, process-url, client-id, client-secret) — see the
  provider section below for the exact CDSE URLs.
- No Cesium Ion token strictly required — Cesium can run on open base imagery/terrain; decide Ion vs
  open at build time.

## Provider recommendation (resolves Open Q1)

**Use the Copernicus Data Space Ecosystem (CDSE) Sentinel Hub for v1 and likely production.** It
exposes the *same* Sentinel Hub API surface the existing scaffold already targets (OAuth
client-credentials → Process API), but on a **free tier of 40,000 processing units/month** — no
commercial contract to start. Move to commercial Sentinel Hub only if sustained globe traffic
exceeds the free quota even after caching.

| | CDSE Sentinel Hub (recommended) | Commercial Sentinel Hub |
|---|---|---|
| Cost | Free tier, **40,000 PU/month** (+10k openEO credits) | Paid plans, larger/《unlimited》 PU |
| Auth | OAuth2 client-credentials (register OAuth client in CDSE dashboard) | Same flow, sentinel-hub.com dashboard |
| Data | Sentinel-1/2/3/5P, same Process API/evalscripts | Same + commercial datasets |
| When | dev + normal production (with caching) | only if free PU quota is exceeded |

**Exact config values (CDSE):**
```yaml
external:
  sentinel:
    token-url:   https://identity.dataspace.copernicus.eu/auth/realms/CDSE/protocol/openid-connect/token
    process-url: https://sh.dataspace.copernicus.eu/api/v1/process
    client-id:     ${SENTINEL_CLIENT_ID}       # from CDSE dashboard → User Settings → OAuth clients
    client-secret: ${SENTINEL_CLIENT_SECRET}
```
(Commercial equivalents, for reference: token
`https://services.sentinel-hub.com/auth/realms/main/protocol/openid-connect/token`, process
`https://services.sentinel-hub.com/api/v1/process`.)

Token notes that drive the **token-cache** requirement: access tokens are JWTs that **expire after
1 hour**, and the **token endpoint is rate-limited (HTTP 429 if you fetch too often)** — so cache
the token and refresh once near expiry, never per tile.

## Copy-ready reference (P1/P2)

### Tile `{z}/{x}/{y}` → EPSG:3857 bbox
XYZ tiles use Web Mercator with the origin at the top-left. Half the world circumference is
`ORIGIN_SHIFT = 20037508.342789244` m. For a tile at zoom `z`, column `x`, row `y`:

```kotlin
private const val ORIGIN_SHIFT = 20037508.342789244  // pi * 6378137 (WGS84 equatorial radius)

/** Returns [minX, minY, maxX, maxY] in EPSG:3857 for an XYZ tile (origin top-left). */
fun tileBbox3857(z: Int, x: Int, y: Int): List<Double> {
    val span = (2.0 * ORIGIN_SHIFT) / (1 shl z)   // 2^z tiles per axis
    val minX = -ORIGIN_SHIFT + x * span
    val maxX = -ORIGIN_SHIFT + (x + 1) * span
    val maxY =  ORIGIN_SHIFT - y * span
    val minY =  ORIGIN_SHIFT - (y + 1) * span
    return listOf(minX, minY, maxX, maxY)
}
```

Feed it into the Process API request as the bounds (note the explicit 3857 CRS and 256×256 PNG):
```jsonc
{
  "input": {
    "bounds": {
      "bbox": [minX, minY, maxX, maxY],
      "properties": { "crs": "http://www.opengis.net/def/crs/EPSG/0/3857" }
    },
    "data": [{
      "type": "sentinel-2-l2a",
      "dataFilter": { "maxCloudCoverage": 30, "mosaickingOrder": "leastCC" }
    }]
  },
  "output": {
    "width": 256, "height": 256,
    "responses": [{ "identifier": "default", "format": { "type": "image/png" } }]
  },
  "evalscript": "<one of the layer evalscripts below>"
}
```
Add a `time` range under `dataFilter` (e.g. `{ "from": "2026-07-01T00:00:00Z", "to": "2026-07-31T23:59:59Z" }`)
derived from the `date` query param.

### Layer evalscripts (V3)
All use `dataMask` so no-data/out-of-scene pixels come back **transparent** (alpha 0) — essential so
tiles composite cleanly over the globe.

```js
// truecolor — natural color, gain 2.5 (L2A reflectance 0..1 → 0..255 auto-scaled)
//VERSION=3
function setup(){ return { input:["B04","B03","B02","dataMask"], output:{ bands:4 } }; }
function evaluatePixel(s){ return [2.5*s.B04, 2.5*s.B03, 2.5*s.B02, s.dataMask]; }
```
```js
// ndvi — green vigor ramp (red = bare/stressed, green = dense canopy)
//VERSION=3
function setup(){ return { input:["B04","B08","dataMask"], output:{ bands:4 } }; }
const ramp = new ColorRampVisualizer([
  [-0.2, 0xD7191C], [0.0, 0xFDAE61], [0.2, 0xFFFFBF], [0.4, 0xA6D96A], [0.6, 0x1A9641]
]);
function evaluatePixel(s){
  let ndvi = index(s.B08, s.B04);              // (B08-B04)/(B08+B04)
  let [r,g,b] = ramp.process(ndvi);
  return [r, g, b, s.dataMask];
}
```
```js
// ndwi — water/moisture ramp
//VERSION=3
function setup(){ return { input:["B03","B08","dataMask"], output:{ bands:4 } }; }
const ramp = new ColorRampVisualizer([[-0.3, 0x8C510A], [0.0, 0xF6E8C3], [0.3, 0x01665E]]);
function evaluatePixel(s){ let [r,g,b] = ramp.process(index(s.B03, s.B08)); return [r,g,b, s.dataMask]; }
```
```js
// falsecolor — NIR composite, vegetation reads red
//VERSION=3
function setup(){ return { input:["B08","B04","B03","dataMask"], output:{ bands:4 } }; }
function evaluatePixel(s){ return [2.5*s.B08, 2.5*s.B04, 2.5*s.B03, s.dataMask]; }
```
`index(a,b)` and `ColorRampVisualizer` are Sentinel-Hub-provided evalscript helpers; ramp stops are
`[value, 0xRRGGBB]`. Tune the NDVI/NDWI breakpoints to taste.

## Frontend design — Cesium globe (agri-ews)

- New component, e.g. `src/app/dashboard/globe/components/SentinelGlobe.tsx`, **SSR-disabled**
  (`next/dynamic`, `ssr:false`) exactly like `NigeriaRiskMap`. Use **Resium** (`<Viewer>`,
  `<ImageryLayer>`) over CesiumJS.
- Sentinel layer via Cesium `UrlTemplateImageryProvider`:
  `url: /gis/sentinel/tiles/{z}/{x}/{y}.png?layer=ndvi&date=2026-07&access_token=…`.
- **Controls:** layer switcher (True Color / NDVI / NDWI / False Color), **date/time slider** bound
  to the Cesium clock (Sentinel revisit ≈5 days), opacity slider, and the **37 seeded regions** as
  clickable entities.
- **Click-to-analyze:** clicking a coordinate calls the existing coldstart analyzer flow (Kotlin
  `POST /ml/coldstart/predict` → WebSocket result) and shows NDVI/indices for that spot beside the
  imagery — connects the globe to the existing "Custom Field Analyzer" feature section.
- Bundle: Cesium is heavy — lazy-load the globe route, copy Cesium static assets, set
  `CESIUM_BASE_URL`.

## Visualization vs ML features — keep them separate
- **Globe tiles** (this doc): Sentinel Hub Process API → PNG tiles, for *display*.
- **ML features** (`SENTINEL_INTEGRATION_PLAN`): point/bbox **Statistical API** NDVI/NDWI/EVI →
  numbers, to replace the *synthetic* indices in the FastAPI `PredictionsService`
  (`_calculate_spatiotemporal_indices`) and, later, to retrain the model (NDVI isn't in `FEATURES`
  yet, so it's currently cosmetic to the risk score).
Two endpoints, two purposes — do not try to serve model features from tiles or vice versa.

## Realtime & performance summary
- Realtime = on-demand per-viewport tiles + a recent-date default; optional live job status over the
  existing WebSocket.
- Caching (token + tile) and a zoom floor are **non-negotiable** for cost and latency.
- Cloud gaps handled by `maxCloudCoverage` + `leastCC` mosaicking; return transparent tiles on gaps.

## Phased tasks
- **P0** — Sentinel Hub/Copernicus account; fill `external.sentinel.*`; confirm Process API quota. *(pending: needs a CDSE account/creds)*
- **P1** — ✅ **DONE.** Kotlin `GET /gis/sentinel/tiles/{z}/{x}/{y}.png` — `SentinelTileService`
  (cached OAuth token, `tileBbox3857`, Process API → PNG, transparent fallback when unconfigured/
  error) + `SentinelTileController` (role-gated, `access_token` query-param auth via the resolver).
  Compiles; end-to-end render is unverifiable until P0 creds exist.
- **P2** — ✅ **DONE alongside P1.** All four evalscripts (truecolor/ndvi/ndwi/falsecolor) + colormaps
  + `layer` query param already implemented in `SentinelTileService`.
- **P3** — ✅ **DONE.** Postgres `bytea` tile cache (`sentinel_tile_cache`, migration V8;
  `SentinelTileCacheRepository` via `DatabaseClient`, keyed by z/x/y/layer/end-date; only real
  renders cached). Query-param token auth (P1). **Min-zoom floor** (z6–z15; below/above → transparent,
  frontend `minimumLevel` matched) and **per-user token-bucket rate limit**
  (`SentinelTileRateLimiter`, 240 burst / 60 per-sec, 429 on exceed) both added.
- **P4** — ✅ **DONE.** Resium globe at `/dashboard/globe` (`SentinelGlobe.tsx`, ssr:false): no-Ion
  `<Viewer>` on OpenStreetMap base, Sentinel layer via `UrlTemplateImageryProvider` →
  `/gis/sentinel/tiles/...` (WebMercator, `access_token` query param), layer switcher +
  date + opacity controls, 37 seeded regions as `<Entity>` point markers, and a click handler that
  picks the coordinate. Cesium assets copied to `public/cesium` on `postinstall`
  (`scripts/copy-cesium.mjs`). Typechecks; visual render needs a browser + P0 creds.
- **P5** — ✅ **DONE.** Globe click fires the coldstart prediction and streams the WS result into a
  panel, via a shared `usePredictionJob` hook (`src/lib/hooks/usePredictionJob.ts`) reused by the
  crop-health analyzer. Sidebar nav link to `/dashboard/globe` added (role-visible, no perm gate).
- **P6** — CDN caching + processing-unit monitoring/alerts.
- **P7** — ✅ **DONE (indices); retrain pending.** FastAPI now fetches real NDVI/NDWI/EVI from the
  CDSE **Statistical API** (`service/sentinel_client.py`), feeding coldstart inference with a synthetic
  fallback and a `source` flag; real indices already move the coldstart risk score via the
  yield/asset proxies in `_map_features`. The crop-health analyzer was de-duped onto the shared
  `usePredictionJob` hook (mock-data fallback removed). *Remaining: add NDVI as a direct model feature
  + retrain (`train_real_production_model.py`).* Both P7 and the globe now need only **P0** creds.

## Risks & mitigations
- **Processing-unit cost at globe scale** → aggressive tile cache, zoom floor, per-user rate limit, CDN.
- **Token refresh storms** → cached single-flight token.
- **Cesium bundle weight / Next SSR** → dynamic import, lazy route, asset copy.
- **Tile-endpoint auth** (image requests can't set headers) → signed/short-lived query-param token, route-scoped.
- **Cloud/ocean/no-coverage tiles** → transparent fallback, temporal mosaicking.

## Open questions — all resolved
1. ~~Sentinel Hub (commercial) vs Copernicus Data Space account~~ — **RESOLVED: CDSE free tier
   (40k PU/month), see Provider section.** Revisit only if quota is exceeded after caching.
2. ~~Cesium Ion vs open base layers~~ — **RESOLVED: open base layers, no Ion.** Use
   `OpenStreetMapImageryProvider` (or another open XYZ base) + `EllipsoidTerrainProvider`, and clear
   `Ion.defaultAccessToken`. Avoids an Ion account/token and its quota entirely; 3D terrain relief
   isn't needed to view flat imagery. Revisit only if you later want real elevation terrain.
3. ~~Tile cache store for v1~~ — **RESOLVED: Postgres `bytea`.** Mirrors the existing
   `weather_snapshots` cache pattern, one store to operate, transactional with the rest of the app.
   Add `Cache-Control` headers so a CDN can be layered in front later without code change; move to
   object storage/CDN only when tile volume outgrows Postgres.
4. ~~Global date vs per-tile latest cloud-free~~ — **RESOLVED: viewport-wide trailing date window +
   `leastCC` mosaicking, with a UI date override.** A single window across the viewport keeps the
   imagery visually coherent (no per-tile temporal seams), while `mosaickingOrder=leastCC` fills
   cloud gaps within that window. Default window = trailing ~30 days; the date slider moves it.

## Frontend build detail (P4 / P5)

### P4 — Resium globe component
- **Deps & assets:** add `cesium` + `resium`. Cesium ships static Assets/Widgets/Workers — copy them
  to `public/cesium` (copy-webpack-plugin in `next.config`) and set `window.CESIUM_BASE_URL =
  "/cesium"` before first use. Mount the whole thing SSR-disabled (`next/dynamic`, `ssr:false`),
  same pattern as `NigeriaRiskMap`.
- **Structure:**
  - `src/app/dashboard/globe/page.tsx` → dynamically imports `SentinelGlobe` (ssr:false).
  - `components/SentinelGlobe.tsx` → `<Viewer>` configured for **no Ion**:
    ```tsx
    import { Ion, OpenStreetMapImageryProvider, EllipsoidTerrainProvider,
             WebMercatorTilingScheme, UrlTemplateImageryProvider } from "cesium";
    Ion.defaultAccessToken = "";                       // hard-off Ion
    // <Viewer baseLayerPicker={false} geocoder={false} timeline animation
    //   terrainProvider={new EllipsoidTerrainProvider()}
    //   imageryProvider={new OpenStreetMapImageryProvider({ url: "https://tile.openstreetmap.org/" })}>
    ```
  - **Sentinel layer** via `UrlTemplateImageryProvider` (defaults to `WebMercatorTilingScheme`, which
    matches our EPSG:3857 tiles):
    ```tsx
    const sentinel = new UrlTemplateImageryProvider({
      url: `${API}/gis/sentinel/tiles/{z}/{x}/{y}.png?layer=${layer}&date=${date}&access_token=${token}`,
      minimumLevel: 6, maximumLevel: 15,               // matches the backend zoom floor/ceiling
      tilingScheme: new WebMercatorTilingScheme(),
    });
    // <ImageryLayer imageryProvider={sentinel} alpha={opacity} />
    ```
  - **Controls (React state → re-provider):** layer switcher (TrueColor/NDVI/NDWI/FalseColor), date
    slider (drives `date`, bound to the Cesium clock optionally), opacity slider. Changing
    `layer`/`date` swaps the `UrlTemplateImageryProvider`; opacity just sets `ImageryLayer.alpha`.
  - **Region overlays:** `<Entity>` per seeded region from `useRegionsQuery` (point/billboard at
    `Cartesian3.fromDegrees(lng, lat)`), clickable.
- **Token:** reuse `getAuthRepository().getToken()` for the `access_token` query param (see backend
  note — the tiles route accepts it exactly like the WS route does).

### P5 — click-to-analyze wiring
Clicking the globe runs the existing coldstart pipeline and shows the result in a side panel:
- **Pick coordinate:** a Cesium `ScreenSpaceEventHandler` on `LEFT_CLICK` →
  `viewer.camera.pickEllipsoid(click.position, scene.globe.ellipsoid)` →
  `Cartographic.fromCartesian(...)` → `lat/lon` in degrees.
- **Fire prediction:** call the existing `usePredictColdstartMutation({ latitude, longitude, state?,
  cropType?, farmSize? })` (same mutation the crop-health "Custom Field Analyzer" uses) → get `jobId`.
- **Stream status:** reuse `socketService` + the `predictionStatus`/`predictionCompleted` listeners,
  matching on `jobId` — the **already-fixed** lowercase-status dispatch and single-connection socket
  lifecycle apply here unchanged. Render NDVI / indices / risk / recommendation from `result`.
- **DRY:** extract the crop-health analyzer's job-handling into a shared `usePredictionJob(jobId)`
  hook so the globe panel and the analyzer tab share one implementation.

### Backend note for the tiles route auth
`GET /gis/sentinel/tiles/**` must accept the JWT as an `access_token` **query param** (Cesium can't
set an `Authorization` header on imagery requests) — extend `CookieOrHeaderBearerTokenResolver`'s
existing WebSocket-path query-param branch to also cover this exact path, and add the route to
`SecurityConfig` (authenticated, role-gated the same way the dashboard is). This reuses the precise
mechanism already proven for the notifications WebSocket — no new auth concept.
