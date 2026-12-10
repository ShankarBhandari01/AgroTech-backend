-- PostGIS: make the location data queryable as geography rather than as pairs of doubles.
--
-- Everything spatial currently happens in Kotlin. GeoUtils.pointInPolygon loads farm_coordinates
-- out of JSONB and ray-casts per row; GeoUtils.distanceMeters sums haversine over a shift's fixes.
-- Neither can be indexed, so "which agents are near this farm" and "which region contains this
-- point" are sequential scans — on worker_locations, which is partitioned precisely because it is
-- expected to be large.
--
-- The lat/lng columns stay, and stay authoritative. The point columns below are GENERATED, so the
-- write path is untouched: nothing in the application changes, nothing can write a point that
-- disagrees with its coordinates, and no backfill can go stale. Only `farms.boundary` is a real
-- column, because a polygon cannot be derived from two scalars.
--
-- geography rather than geometry: every consumer here asks metric questions (within N metres, how
-- far did they walk) over a country-sized area, and geography answers those on the WGS84 spheroid
-- without anyone choosing a projection. It is slower than a projected geometry, which matters at a
-- scale this is nowhere near.
--
-- Longitude first in ST_MakePoint — it takes (x, y), and x is longitude. Reversing it is the
-- classic PostGIS bug: it puts Nigeria in the Indian Ocean and every distance comes back wrong
-- rather than failing.

CREATE EXTENSION IF NOT EXISTS postgis;


-- Agent trails ---------------------------------------------------------------------------------
-- Partitioned by recorded_at: ADD COLUMN and CREATE INDEX both propagate to existing and future
-- partitions, so FieldRetentionJob keeps creating usable monthly partitions with no change.
ALTER TABLE worker_locations
    ADD COLUMN IF NOT EXISTS geog geography(Point, 4326)
    GENERATED ALWAYS AS (ST_SetSRID(ST_MakePoint(longitude, latitude), 4326)::geography) STORED;

CREATE INDEX IF NOT EXISTS idx_worker_locations_geog ON worker_locations USING GIST (geog);

COMMENT ON COLUMN worker_locations.geog IS
    'Generated from longitude/latitude. Indexed for proximity queries (ST_DWithin) and for measuring a shift trail with ST_Length(ST_MakeLine(...)) instead of summing haversine in the application.';


-- Farms ----------------------------------------------------------------------------------------
ALTER TABLE farms
    ADD COLUMN IF NOT EXISTS geog geography(Point, 4326)
    GENERATED ALWAYS AS (ST_SetSRID(ST_MakePoint(longitude, latitude), 4326)::geography) STORED;

-- Not generated: farm_coordinates is a JSONB array of {lat,lng} objects, and deriving a polygon
-- from it needs an aggregate over the array, which is not an immutable scalar expression.
-- farm_coordinates remains the source of truth and is still served verbatim to clients
-- (FarmResponse.farmCoordinates is raw JSON text), so this column is additive.
ALTER TABLE farms
    ADD COLUMN IF NOT EXISTS boundary geography(Polygon, 4326);

CREATE INDEX IF NOT EXISTS idx_farms_geog ON farms USING GIST (geog);
CREATE INDEX IF NOT EXISTS idx_farms_boundary ON farms USING GIST (boundary);

-- Backfill the boundary from the JSONB rings.
--
-- Three things the incoming data does that a naive ST_MakePolygon would choke on:
--   * key drift — FarmServiceImpl already accepts lat/latitude and lng/longitude, so both spellings
--     exist in rows written by different client versions;
--   * open rings — the app never closed them because ray casting does not care, while a polygon
--     ring must return to its first point;
--   * degenerate and self-intersecting rings — fewer than three distinct points, or a bow tie
--     drawn by a finger on a phone.
-- The first two are repaired here. The third is left NULL rather than guessed at: ST_MakeValid can
-- turn a bow tie into a MultiPolygon, which this column cannot hold and which is not obviously the
-- shape the farmer drew. A NULL boundary is the same "unknown" the code already handles.
WITH ring AS (
    SELECT f.id,
           ST_MakeLine(
               ST_SetSRID(
                   ST_MakePoint(
                       COALESCE((e ->> 'lng')::double precision, (e ->> 'longitude')::double precision),
                       COALESCE((e ->> 'lat')::double precision, (e ->> 'latitude')::double precision)
                   ),
                   4326
               )
               ORDER BY ord
           ) AS line
      FROM farms f
      CROSS JOIN LATERAL jsonb_array_elements(f.farm_coordinates) WITH ORDINALITY AS t(e, ord)
     WHERE jsonb_typeof(f.farm_coordinates) = 'array'
       AND COALESCE(e ->> 'lng', e ->> 'longitude') IS NOT NULL
       AND COALESCE(e ->> 'lat', e ->> 'latitude') IS NOT NULL
     GROUP BY f.id
),
closed AS (
    SELECT id,
           CASE WHEN ST_IsClosed(line) THEN line
                ELSE ST_AddPoint(line, ST_StartPoint(line))
           END AS line
      FROM ring
     WHERE ST_NPoints(line) >= 3
),
poly AS (
    SELECT id, ST_MakePolygon(line) AS geom
      FROM closed
     WHERE ST_NPoints(line) >= 4          -- a closed ring needs 4 points: 3 corners plus the repeat
)
UPDATE farms f
   SET boundary = poly.geom::geography
  FROM poly
 WHERE f.id = poly.id
   AND ST_IsValid(poly.geom);

COMMENT ON COLUMN farms.boundary IS
    'Polygon derived from farm_coordinates, which stays the source of truth. NULL when the ring was degenerate or self-intersecting. Lets ST_Covers replace GeoUtils.pointInPolygon for photo-location checks.';


-- Regions --------------------------------------------------------------------------------------
-- latitude/longitude are numeric(10,7) here, not double precision, so the cast is explicit.
ALTER TABLE regions
    ADD COLUMN IF NOT EXISTS geog geography(Point, 4326)
    GENERATED ALWAYS AS (
        ST_SetSRID(ST_MakePoint(longitude::double precision, latitude::double precision), 4326)::geography
    ) STORED;

CREATE INDEX IF NOT EXISTS idx_regions_geog ON regions USING GIST (geog);


-- Photo EXIF -----------------------------------------------------------------------------------
-- Nullable on both sides: a photo with no EXIF GPS yields NULL, which is already how the
-- authenticity check reads "location unknown". This is the other half of the ST_Covers query —
-- was the photo taken inside the farm it was attached to.
ALTER TABLE uploaded_media
    ADD COLUMN IF NOT EXISTS geog geography(Point, 4326)
    GENERATED ALWAYS AS (ST_SetSRID(ST_MakePoint(exif_lng, exif_lat), 4326)::geography) STORED;

CREATE INDEX IF NOT EXISTS idx_uploaded_media_geog ON uploaded_media USING GIST (geog);
