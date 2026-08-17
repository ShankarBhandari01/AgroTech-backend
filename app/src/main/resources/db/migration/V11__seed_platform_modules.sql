-- Seed standard platform modules into modules table
CREATE TABLE IF NOT EXISTS public.modules (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(100) NOT NULL,
    description TEXT,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT NOW()
);

-- Drop tenant_id column if it pre-existed on modules table
ALTER TABLE public.modules DROP COLUMN IF EXISTS tenant_id;

-- Create unique index on name if it doesn't exist so ON CONFLICT (name) succeeds
CREATE UNIQUE INDEX IF NOT EXISTS idx_modules_name ON public.modules (name);

INSERT INTO public.modules (name, description) VALUES
    ('sentinelearth', 'Interactive 3D Sentinel Earth Satellite Imagery & GIS'),
    ('dashboard', 'Platform Overview & Early Warning Dashboard'),
    ('crop-health', 'Crop Health Monitoring & Satellite Spectral Vigor'),
    ('weather', '168h Telemetry & Weather Forecasts'),
    ('alerts', 'Active Early Warning Risk Alerts'),
    ('reports', 'Analytics & Intervention Reports'),
    ('users', 'User Management & RBAC Permissions'),
    ('farmers', 'Farmer Directory & Vulnerability Scores'),
    ('tenants', 'Tenant & Multi-Organization Management'),
    ('settings', 'System Settings & Configuration'),
    ('roles', 'Role & Permission Management'),
    ('interventions', 'Field Extension Interventions')
ON CONFLICT (name) DO UPDATE SET
    description = EXCLUDED.description,
    updated_at = NOW();
