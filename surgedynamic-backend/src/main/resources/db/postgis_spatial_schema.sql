CREATE EXTENSION IF NOT EXISTS postgis;

ALTER TABLE sd_geo_zone_boundaries
    ADD COLUMN IF NOT EXISTS geom GEOMETRY(Polygon, 4326);

CREATE INDEX IF NOT EXISTS idx_geo_zones_gist
    ON sd_geo_zone_boundaries USING GIST (geom);

-- Spatial lookup query using ST_Covers (includes boundary) + Priority & Area Tie-Breaker:
-- SELECT zone_code, priority
-- FROM sd_geo_zone_boundaries
-- WHERE ST_IsValid(geom)
--   AND ST_Covers(geom, ST_SetSRID(ST_MakePoint(:lng, :lat), 4326))
-- ORDER BY priority DESC, ST_Area(geom) ASC, zone_code ASC;
