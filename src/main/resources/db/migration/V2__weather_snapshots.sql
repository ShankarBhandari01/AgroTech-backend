-- V2__weather_snapshots.sql
-- Genuinely Kotlin-native addition — no Nest/Drizzle counterpart in agrotech. WeatherService
-- caches every external weather/soil lookup here (see WeatherSnapshotEntity.kt).
CREATE TABLE IF NOT EXISTS weather_snapshots (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    latitude DOUBLE PRECISION NOT NULL,
    longitude DOUBLE PRECISION NOT NULL,
    temperature_c DOUBLE PRECISION NOT NULL,
    humidity_percent DOUBLE PRECISION NOT NULL,
    rainfall_mm DOUBLE PRECISION NOT NULL,
    wind_speed_kmh DOUBLE PRECISION NOT NULL,
    soil_moisture_percent DOUBLE PRECISION NOT NULL DEFAULT 42.5,
    soil_temperature_c DOUBLE PRECISION NOT NULL DEFAULT 24.2,
    soil_type VARCHAR(100) NOT NULL DEFAULT 'Loamy Clay',
    ph_level DOUBLE PRECISION NOT NULL DEFAULT 6.8,
    nitrogen_ppm DOUBLE PRECISION NOT NULL DEFAULT 140.0,
    phosphorus_ppm DOUBLE PRECISION NOT NULL DEFAULT 35.0,
    potassium_ppm DOUBLE PRECISION NOT NULL DEFAULT 180.0,
    recorded_at TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_weather_snapshots_lat_lon ON weather_snapshots(latitude, longitude);
