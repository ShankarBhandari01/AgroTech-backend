-- V7__seed_nigeria_regions.sql
-- Seeds all 36 Nigerian states + the Federal Capital Territory (37 rows) into `regions`.
--
-- Sources (authentic):
--   * Coordinates  = each state's capital city (decimal degrees, WGS84) — the point the dashboard
--                    map drops a marker on. FCT uses Abuja.
--   * district     = the state's official geopolitical zone (North Central / North East /
--                    North West / South East / South South / South West).
--   * area_hectares = the state's official land area (km² x 100), per Wikipedia "States of Nigeria".
--   * farmers_count = number of AGRICULTURAL HOUSEHOLDS from the NBS National Agricultural Sample
--                    Census (NASC) 2022 — the closest official, verifiable "farmers per state"
--                    figure. Only four state figures are published in the public NASC summaries
--                    (Kano 2,400,000; Kaduna 2,000,000; Ekiti 478,000; Bayelsa 335,000; national
--                    total 40.2m). The complete state-by-state table lives only inside NBS's full
--                    census report/microdata (nigerianstat.gov.ng — not machine-fetchable here), so
--                    the remaining states are seeded 0 rather than with invented numbers. Replace a
--                    0 the moment the verified NASC per-state value is in hand — do NOT estimate.
--
-- Idempotent: `regions` has no unique constraint on name (see the Drizzle schema), so each row is
-- inserted only when no region of that name already exists. Re-running (or running against a DB
-- that already has some of these) is a no-op for the rows already present, and never duplicates or
-- overwrites existing data.

INSERT INTO regions (name, district, latitude, longitude, area_hectares, farmers_count)
SELECT v.name, v.district, v.latitude, v.longitude, v.area_hectares, v.farmers_count
FROM (VALUES
    --  name                          zone            lat       lon    area_ha  farmers_count
    ('Abia State',                  'South East',    5.5320,  7.4860,  632000,        0),
    ('Adamawa State',               'North East',    9.2035, 12.4954, 3691700,        0),
    ('Akwa Ibom State',             'South South',   5.0377,  7.9128,  708100,        0),
    ('Anambra State',               'South East',    6.2120,  7.0740,  484400,        0),
    ('Bauchi State',                'North East',   10.3103,  9.8439, 4589300,        0),
    ('Bayelsa State',               'South South',   4.9267,  6.2676, 1077300,   335000),  -- NASC 2022 (lowest)
    ('Benue State',                 'North Central', 7.7306,  8.5211, 3405900,        0),
    ('Borno State',                 'North East',   11.8464, 13.1601, 7089800,        0),
    ('Cross River State',           'South South',   4.9757,  8.3417, 2015600,        0),
    ('Delta State',                 'South South',   6.2059,  6.7267, 1769800,        0),
    ('Ebonyi State',                'South East',    6.3249,  8.1137,  640000,        0),
    ('Edo State',                   'South South',   6.3350,  5.6037, 1955900,        0),
    ('Ekiti State',                 'South West',    7.6211,  5.2214,  635300,   478000),  -- NASC 2022
    ('Enugu State',                 'South East',    6.4584,  7.5464, 1316100,        0),
    ('Gombe State',                 'North East',   10.2897, 11.1673, 1876800,        0),
    ('Imo State',                   'South East',    5.4763,  7.0257,  553000,        0),
    ('Jigawa State',                'North West',   11.7566,  9.3389, 2315400,        0),
    ('Kaduna State',                'North West',   10.5222,  7.4383, 4605300,  2000000),  -- NASC 2022
    ('Kano State',                  'North West',   12.0022,  8.5920, 2013100,  2400000),  -- NASC 2022 (highest)
    ('Katsina State',               'North West',   12.9908,  7.6018, 2419200,        0),
    ('Kebbi State',                 'North West',   12.4539,  4.1975, 3680000,        0),
    ('Kogi State',                  'North Central', 7.8023,  6.7333, 2983300,        0),
    ('Kwara State',                 'North Central', 8.4966,  4.5421, 3682500,        0),
    ('Lagos State',                 'South West',    6.6018,  3.3515,  357700,        0),
    ('Nasarawa State',              'North Central', 8.4939,  8.5157, 2625600,        0),
    ('Niger State',                 'North Central', 9.6139,  6.5569, 7636300,        0),
    ('Ogun State',                  'South West',    7.1557,  3.3451, 1698100,        0),
    ('Ondo State',                  'South West',    7.2571,  5.2058, 1550000,        0),
    ('Osun State',                  'South West',    7.7719,  4.5569,  925100,        0),
    ('Oyo State',                   'South West',    7.3775,  3.9470, 2845400,        0),
    ('Plateau State',               'North Central', 9.8965,  8.8583, 3091300,        0),
    ('Rivers State',                'South South',   4.8156,  7.0498, 1107700,        0),
    ('Sokoto State',                'North West',   13.0059,  5.2476, 2597300,        0),
    ('Taraba State',                'North East',    8.8940, 11.3603, 5447300,        0),
    ('Yobe State',                  'North East',   11.7480, 11.9660, 4550200,        0),
    ('Zamfara State',               'North West',   12.1628,  6.6614, 3976200,        0),
    ('Federal Capital Territory',   'North Central', 9.0765,  7.3986,  731500,        0)
) AS v(name, district, latitude, longitude, area_hectares, farmers_count)
WHERE NOT EXISTS (
    SELECT 1 FROM regions r WHERE r.name = v.name
);
