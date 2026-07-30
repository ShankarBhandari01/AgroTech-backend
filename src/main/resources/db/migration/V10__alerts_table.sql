-- Real, tenant-scoped alerts backing the dashboard's "Active Alerts" / "Risk & Warning Incident
-- Intelligence" widgets. Previously the active-alerts endpoint returned two hardcoded demo items
-- (AdminDashboardActiveAlertsUseCase) that didn't even match the frontend Alert shape, so nothing
-- rendered. This gives alerts a persisted table with the exact columns the frontend `Alert` type
-- reads (level/status/region_name/affected_*/issued_at/…), tenant-scoped like the rest of the
-- dashboard.
CREATE TABLE IF NOT EXISTS alerts (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id         UUID,
    region_id         UUID REFERENCES regions (id),
    level             VARCHAR(20)  NOT NULL DEFAULT 'medium', -- critical | high | medium | low
    type              VARCHAR(50)  NOT NULL,                  -- pest_control | irrigation | disease_management | ...
    title             VARCHAR(255) NOT NULL,
    description       TEXT,
    affected_farmers  INTEGER      NOT NULL DEFAULT 0,
    affected_hectares NUMERIC      NOT NULL DEFAULT 0,
    crop              VARCHAR(50),
    issued_at         TIMESTAMP    NOT NULL DEFAULT NOW(),
    expires_at        TIMESTAMP,
    status            VARCHAR(20)  NOT NULL DEFAULT 'active',  -- active | acknowledged | resolved
    assigned_to       UUID,
    risk_score        NUMERIC      NOT NULL DEFAULT 0,
    created_at        TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMP    NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_alerts_tenant_status ON alerts (tenant_id, status);

-- Seed a few active alerts per tenant that actually has farmers, anchored to a region where that
-- tenant's farmers sit (so region_name resolves and the alert is relevant). Data-driven off
-- farmer_profiles rather than hardcoded tenant UUIDs, so it populates whatever tenant owns data in
-- this environment. Idempotent: re-running skips (tenant, title) pairs that already exist.
INSERT INTO alerts (tenant_id, region_id, level, type, title, description,
                    affected_farmers, affected_hectares, crop, issued_at, expires_at, status, risk_score)
SELECT sub.tenant_id,
       sub.region_id,
       v.level,
       v.type,
       v.title,
       v.description,
       v.affected_farmers,
       v.affected_hectares,
       v.crop,
       NOW() - (v.age_hours || ' hours')::interval,
       NOW() + INTERVAL '7 days',
       v.status,
       v.risk_score
FROM (
    -- one representative region per tenant (the region with the most of that tenant's farmers)
    SELECT DISTINCT ON (fp.tenant_id) fp.tenant_id, fp.region_id
    FROM farmer_profiles fp
    WHERE fp.tenant_id IS NOT NULL AND fp.region_id IS NOT NULL
    GROUP BY fp.tenant_id, fp.region_id
    ORDER BY fp.tenant_id, COUNT(*) DESC
) sub
CROSS JOIN (VALUES
    ('high',     'pest_control',        'Fall Armyworm outbreak detected',
     'Satellite NDVI decline and field scouting indicate Fall Armyworm pressure. Scout affected plots and treat within 72 hours.',
     120, 340.5, 'maize', 6,  78.0, 'active'),
    ('critical', 'disease_management',  'Elevated blight risk after rainfall',
     'Humidity and temperature are in the fungal-blight window. Apply preventive fungicide to susceptible fields.',
     95,  180.0, 'wheat', 3,  88.0, 'active'),
    ('medium',   'irrigation',          'Soil moisture below threshold',
     'NDWI indicates declining soil moisture across monitored fields. Consider supplemental irrigation this week.',
     64,  210.0, 'rice',  18, 52.0, 'active')
) AS v(level, type, title, description, affected_farmers, affected_hectares, crop, age_hours, risk_score, status)
WHERE NOT EXISTS (
    SELECT 1 FROM alerts a WHERE a.tenant_id = sub.tenant_id AND a.title = v.title
);
