-- Single round-trip login lookup: returns the user row plus its role names as a text[],
-- avoiding a separate roles query on every login.
CREATE OR REPLACE FUNCTION public.authenticate_user(
    p_tenant_id uuid,
    p_email text)
    RETURNS TABLE(user_id uuid, tenant_id uuid, email text, password_hash text, roles text[])
    LANGUAGE 'sql'
    COST 100
    VOLATILE PARALLEL UNSAFE
    ROWS 1000

AS $BODY$
SELECT
    u.id,
    u.tenant_id,
    u.email,
    u.password_hash,
    COALESCE(
        ARRAY_AGG(r.name) FILTER (WHERE r.name IS NOT NULL),
        '{}'
    )
FROM users u
LEFT JOIN user_roles ur ON ur.user_id = u.id
LEFT JOIN roles r ON r.id = ur.role_id
WHERE u.tenant_id = p_tenant_id
  AND u.email = p_email
GROUP BY
    u.id,
    u.tenant_id,
    u.email,
    u.password_hash;
$BODY$;
