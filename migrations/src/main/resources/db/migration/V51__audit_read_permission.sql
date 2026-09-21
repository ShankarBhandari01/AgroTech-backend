-- The audit trail was unreachable by design accident.
--
-- Authz.AUDIT_READ named 'audit:read', but no permission row of that name was ever seeded, and
-- 'reports:read' — its only alternative — was granted to no role at all. The gate was also a
-- conjunction (admin role AND the permission), so the endpoints resolved to: readable only by
-- holders of the '*:*' wildcard, which is OWNER and SUPER_ADMIN. Even ADMIN received a 403.
--
-- Seed the permission and grant it, so the gate has something to open on.

INSERT INTO permissions (name, description)
VALUES ('audit:read', 'Read a user activity trail')
ON CONFLICT (name) DO NOTHING;

-- Roles are per-tenant, so this matches by name across every tenant's row.
--
-- EXTENSION_WORKER is included on purpose: a worker should be able to see what happened to a farmer
-- they registered. AdminAuditLogController holds them to exactly that — the createdBy scope — so
-- this grant opens the door without widening what is behind it.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
CROSS JOIN permissions p
WHERE r.name IN ('ADMIN', 'SUPER_ADMIN', 'OWNER', 'EXTENSION_WORKER')
  AND p.name = 'audit:read'
ON CONFLICT DO NOTHING;
