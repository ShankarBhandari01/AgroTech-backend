-- Defense-in-depth follow-up to V5: now that farmer_profiles / extension_worker_profiles /
-- office_user_profiles carry tenant_id directly, get_current_user_profile() asserts each
-- profile row belongs to the SAME tenant as the user row, not just the same user_id. This is
-- redundant in the normal case (a profile's user_id already uniquely identifies one user, whose
-- tenant_id can't legitimately differ from its own profile's) — the point is that if data ever
-- got corrupted or mis-migrated, this fails closed (returns no profile) instead of silently
-- surfacing another tenant's data through GET /auth/me.
CREATE OR REPLACE FUNCTION public.get_current_user_profile(p_user_id uuid)
RETURNS TABLE (
    user_id uuid,
    email text,
    first_name text,
    last_name text,
    phone text,
    status text,
    tenant jsonb,
    roles jsonb,
    extension_worker jsonb,
    farmer jsonb,
    office_profile jsonb
)
LANGUAGE 'sql'
STABLE
AS $BODY$
SELECT
    u.id,
    u.email,
    u.first_name,
    u.last_name,
    u.phone,
    u.status,
    (
        SELECT jsonb_build_object('id', t.id, 'name', t.name, 'slug', t.slug, 'status', t.status, 'type', t.type)
        FROM tenants t WHERE t.id = u.tenant_id
    ) AS tenant,
    (
        SELECT COALESCE(jsonb_agg(role_data), '[]'::jsonb)
        FROM (
            SELECT jsonb_build_object(
                'id', r.id,
                'name', r.name,
                'description', r.description,
                'permissions', (
                    SELECT COALESCE(jsonb_agg(jsonb_build_object('id', p.id, 'name', p.name, 'description', p.description)), '[]'::jsonb)
                    FROM role_permissions rp
                    INNER JOIN permissions p ON p.id = rp.permission_id
                    WHERE rp.role_id = r.id
                )
            ) AS role_data
            FROM roles r
            INNER JOIN user_roles ur ON ur.role_id = r.id
            WHERE ur.user_id = u.id
        ) roles_sub
    ) AS roles,
    (
        SELECT jsonb_build_object(
            'regionId', ewp.region_id,
            'activeCases', ewp.active_cases,
            'region', (
                SELECT jsonb_build_object('id', reg.id, 'name', reg.name, 'district', reg.district)
                FROM regions reg WHERE reg.id = ewp.region_id
            ),
            'specialties', (
                SELECT COALESCE(jsonb_agg(jsonb_build_object('id', s.id, 'name', s.name, 'description', s.description)), '[]'::jsonb)
                FROM extension_worker_specialties ews
                INNER JOIN specialties s ON s.id = ews.specialty_id
                WHERE ews.worker_id = ewp.id
            )
        )
        FROM extension_worker_profiles ewp WHERE ewp.user_id = u.id AND ewp.tenant_id = u.tenant_id
    ) AS extension_worker,
    (
        SELECT jsonb_build_object(
            'verificationStatus', fp.verification_status,
            'vulnerabilityScore', fp.vulnerability_score,
            'regionId', fp.region_id,
            'region', (
                SELECT jsonb_build_object('id', reg.id, 'name', reg.name, 'district', reg.district)
                FROM regions reg WHERE reg.id = fp.region_id
            )
        )
        FROM farmer_profiles fp WHERE fp.user_id = u.id AND fp.tenant_id = u.tenant_id
    ) AS farmer,
    (
        SELECT jsonb_build_object(
            'employeeCode', op.employee_code,
            'jobTitle', op.job_title,
            'department', op.department,
            'designation', op.designation
        )
        FROM office_user_profiles op WHERE op.user_id = u.id AND op.tenant_id = u.tenant_id
    ) AS office_profile
FROM users u
WHERE u.id = p_user_id;
$BODY$;
