-- V8__sentinel_tile_cache.sql
-- Cache for rendered Sentinel-2 map tiles (see SentinelTileService / docs/SENTINEL_GLOBE_PLAN.md).
-- Sentinel Hub bills processing units per rendered tile, and a globe fans out to thousands of tiles,
-- so every tile is cached by its identity (z/x/y/layer + the resolved end-date of its imagery
-- window). Tiles are effectively immutable for a past date_key; the current day's tiles simply get a
-- new date_key tomorrow, so no explicit TTL/eviction is needed for correctness.
CREATE TABLE IF NOT EXISTS sentinel_tile_cache (
    z          INTEGER NOT NULL,
    x          INTEGER NOT NULL,
    y          INTEGER NOT NULL,
    layer      VARCHAR(20) NOT NULL,
    date_key   VARCHAR(10) NOT NULL,   -- YYYY-MM-DD end-of-window the tile was rendered for
    png        BYTEA NOT NULL,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (z, x, y, layer, date_key)
);
