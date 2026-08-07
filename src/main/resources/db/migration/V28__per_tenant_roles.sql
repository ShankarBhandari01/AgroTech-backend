-- Roles are supposed to be per-tenant — the table has had `tenant_id` all along — but the unique
-- constraint was on `name` ALONE. That made the design impossible to use: the first tenant to
-- create a role named ADMIN owned that name globally, and every tenant created afterwards could
-- have no roles at all. In practice one tenant held all seven and the rest held none, so a newly
-- created organisation was unusable: nobody in it could be given a role.
--
-- Two consequences of the old shape, both fixed here:
--   1. seeding roles for a new tenant failed on a duplicate-name violation
--   2. RoleRepository.findByName(name) had no tenant to filter on, so assigning "OWNER" inside a
--      new tenant resolved to ANOTHER tenant's OWNER row — a cross-tenant authorisation link
ALTER TABLE roles DROP CONSTRAINT IF EXISTS roles_name_unique;
ALTER TABLE roles ADD CONSTRAINT roles_tenant_name_unique UNIQUE (tenant_id, name);

CREATE INDEX IF NOT EXISTS idx_roles_tenant ON roles (tenant_id);

-- Backfill every tenant that has no roles, using the PLATFORM tenant as the template so a new
-- organisation starts with the same role names and permission sets that the platform itself uses.
--
-- SUPER_ADMIN is deliberately excluded: it is a platform-level role, and minting one inside every
-- customer organisation would hand each of them the platform's own top privilege.
WITH template AS (
    SELECT r.id, r.name, r.description
      FROM roles r
      JOIN tenants t ON t.id = r.tenant_id
     WHERE t.type = 'PLATFORM'
       AND r.name <> 'SUPER_ADMIN'
),
targets AS (
    SELECT t.id AS tenant_id
      FROM tenants t
     WHERE t.type <> 'PLATFORM'
       AND NOT EXISTS (SELECT 1 FROM roles r WHERE r.tenant_id = t.id)
),
inserted AS (
    INSERT INTO roles (tenant_id, name, description)
    SELECT tg.tenant_id, tp.name, tp.description
      FROM targets tg CROSS JOIN template tp
    ON CONFLICT (tenant_id, name) DO NOTHING
    RETURNING id, tenant_id, name
)
-- Copy each template role's permission set onto the newly created role of the same name.
-- `permissions` is global (no tenant_id), so only the role_permissions link needs creating.
INSERT INTO role_permissions (role_id, permission_id)
SELECT i.id, rp.permission_id
  FROM inserted i
  JOIN template tp ON tp.name = i.name
  JOIN role_permissions rp ON rp.role_id = tp.id
ON CONFLICT (role_id, permission_id) DO NOTHING;
