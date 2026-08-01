-- 1. Insert new granular permissions
INSERT INTO permissions (name, description) VALUES ('farmers:create', 'Permission for farmers:create') ON CONFLICT (name) DO NOTHING;
INSERT INTO permissions (name, description) VALUES ('farmers:update', 'Permission for farmers:update') ON CONFLICT (name) DO NOTHING;
INSERT INTO permissions (name, description) VALUES ('farmers:delete', 'Permission for farmers:delete') ON CONFLICT (name) DO NOTHING;

-- 2. Assign granular permissions (create, read, update) to EXTENSION_WORKER roles across all tenants
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
CROSS JOIN permissions p
WHERE r.name = 'EXTENSION_WORKER' 
  AND p.name IN ('farmers:create', 'farmers:update', 'farmers:read')
ON CONFLICT DO NOTHING;

-- 3. Revoke the catch-all 'farmers:manage' permission from EXTENSION_WORKER
DELETE FROM role_permissions
WHERE role_id IN (SELECT id FROM roles WHERE name = 'EXTENSION_WORKER')
  AND permission_id = (SELECT id FROM permissions WHERE name = 'farmers:manage');

-- 4. Assign the new granular permissions to ADMIN, SUPER_ADMIN, and OWNER
-- (They retain farmers:manage, but we explicitly grant these too for compatibility)
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
CROSS JOIN permissions p
WHERE r.name IN ('ADMIN', 'SUPER_ADMIN', 'OWNER') 
  AND p.name IN ('farmers:create', 'farmers:update', 'farmers:delete')
ON CONFLICT DO NOTHING;
