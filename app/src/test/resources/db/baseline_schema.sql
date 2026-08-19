--
-- Baseline fixture for the migration tests. NOT a migration: it lives outside db/migration and
-- Flyway never reads it.
--
-- This is the PRODUCTION schema as it stands, structure only, captured with
--   pg_dump --schema-only --no-owner --no-privileges
-- plus the rows of flyway_schema_history (as INSERTs, because JDBC cannot run COPY FROM stdin),
-- so Flyway starts where production starts and applies only the migrations under test.
--
-- Why the whole current schema rather than a V1 baseline: there is no V1. The base schema was
-- created by Nest/Drizzle before the Kotlin cutover, so db/migration cannot build a database from
-- nothing — V3 fails with `relation "users" does not exist`. Replaying the migrations was never an
-- option, and testing new migrations against the schema they will actually meet is the more
-- faithful check regardless.
--
-- Contains no rows from any application table. Regenerate when the production schema moves; the
-- exact commands are in MigrationTestSupport's documentation.
--
-- Captured: 2026-08-18
--

--
-- PostgreSQL database dump
--


-- Dumped from database version 17.11
-- Dumped by pg_dump version 17.11

SET statement_timeout = 0;
SET lock_timeout = 0;
SET idle_in_transaction_session_timeout = 0;
SET transaction_timeout = 0;
SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SELECT pg_catalog.set_config('search_path', '', false);
SET check_function_bodies = false;
SET xmloption = content;
SET client_min_messages = warning;
SET row_security = off;

--
-- Name: drizzle; Type: SCHEMA; Schema: -; Owner: -
--

CREATE SCHEMA drizzle;


--
-- Name: tenant_status; Type: TYPE; Schema: public; Owner: -
--

CREATE TYPE public.tenant_status AS ENUM (
    'ACTIVE',
    'SUSPENDED',
    'DELETED',
    'PENDING',
    'REJECTED'
);


--
-- Name: tenant_type; Type: TYPE; Schema: public; Owner: -
--

CREATE TYPE public.tenant_type AS ENUM (
    'PLATFORM',
    'GOVERNMENT',
    'NGO',
    'COMPANY',
    'COOPERATIVE'
);


--
-- Name: app_current_tenant(); Type: FUNCTION; Schema: public; Owner: -
--

CREATE FUNCTION public.app_current_tenant() RETURNS uuid
    LANGUAGE sql STABLE
    AS $$ SELECT nullif(current_setting('app.tenant_id', true), '')::uuid $$;


--
-- Name: app_platform_scope(); Type: FUNCTION; Schema: public; Owner: -
--

CREATE FUNCTION public.app_platform_scope() RETURNS boolean
    LANGUAGE sql STABLE
    AS $$ SELECT coalesce(current_setting('app.platform_scope', true), '') = 'on' $$;


--
-- Name: authenticate_user(uuid, text); Type: FUNCTION; Schema: public; Owner: -
--

CREATE FUNCTION public.authenticate_user(p_tenant_id uuid, p_email text) RETURNS TABLE(user_id uuid, tenant_id uuid, email text, password_hash text, roles text[])
    LANGUAGE sql
    AS $$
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
$$;


--
-- Name: get_current_user_profile(uuid); Type: FUNCTION; Schema: public; Owner: -
--

CREATE FUNCTION public.get_current_user_profile(p_user_id uuid) RETURNS TABLE(user_id uuid, email text, first_name text, last_name text, phone text, status text, reference_no text, tenant jsonb, roles jsonb, extension_worker jsonb, farmer jsonb, office_profile jsonb)
    LANGUAGE sql STABLE
    AS $$
SELECT
    u.id,
    u.email,
    u.first_name,
    u.last_name,
    u.phone,
    u.status,
    u.reference_no,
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
$$;


SET default_tablespace = '';

SET default_table_access_method = heap;

--
-- Name: __drizzle_migrations; Type: TABLE; Schema: drizzle; Owner: -
--

CREATE TABLE drizzle.__drizzle_migrations (
    id integer NOT NULL,
    hash text NOT NULL,
    created_at bigint
);


--
-- Name: __drizzle_migrations_id_seq; Type: SEQUENCE; Schema: drizzle; Owner: -
--

CREATE SEQUENCE drizzle.__drizzle_migrations_id_seq
    AS integer
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: __drizzle_migrations_id_seq; Type: SEQUENCE OWNED BY; Schema: drizzle; Owner: -
--

ALTER SEQUENCE drizzle.__drizzle_migrations_id_seq OWNED BY drizzle.__drizzle_migrations.id;


--
-- Name: alerts; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.alerts (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    tenant_id uuid,
    region_id uuid,
    level character varying(20) DEFAULT 'medium'::character varying NOT NULL,
    type character varying(50) NOT NULL,
    title character varying(255) NOT NULL,
    description text,
    affected_farmers integer DEFAULT 0 NOT NULL,
    affected_hectares numeric DEFAULT 0 NOT NULL,
    crop character varying(50),
    issued_at timestamp without time zone DEFAULT now() NOT NULL,
    expires_at timestamp without time zone,
    status character varying(20) DEFAULT 'active'::character varying NOT NULL,
    assigned_to uuid,
    risk_score numeric DEFAULT 0 NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL
);

ALTER TABLE ONLY public.alerts FORCE ROW LEVEL SECURITY;


--
-- Name: crop_health; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.crop_health (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    region_id uuid NOT NULL,
    crop_id uuid NOT NULL,
    ndvi_score real NOT NULL,
    pest_pressure real NOT NULL,
    disease_incidence real NOT NULL,
    yield_forecast_pct real NOT NULL,
    stage character varying(50) NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL
);


--
-- Name: crops; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.crops (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    name character varying(100) NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL
);


--
-- Name: extension_worker_profiles; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.extension_worker_profiles (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    user_id uuid NOT NULL,
    region_id uuid NOT NULL,
    active_cases integer DEFAULT 0 NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    tenant_id uuid NOT NULL
);

ALTER TABLE ONLY public.extension_worker_profiles FORCE ROW LEVEL SECURITY;


--
-- Name: extension_worker_specialties; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.extension_worker_specialties (
    worker_id uuid NOT NULL,
    specialty_id uuid NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL
);


--
-- Name: farmer_predictions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.farmer_predictions (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    farmer_id uuid,
    model_version character varying(50) DEFAULT 'v1.0'::character varying NOT NULL,
    status character varying(50) DEFAULT 'queued'::character varying NOT NULL,
    input jsonb NOT NULL,
    result jsonb,
    confidence real,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    tenant_id uuid NOT NULL,
    task_type character varying(80) DEFAULT 'CROP_HEALTH_VULNERABILITY'::character varying NOT NULL,
    entity_type character varying(50) DEFAULT 'FARMER'::character varying,
    entity_id character varying(120),
    execution_time_ms integer,
    error_message text,
    updated_at timestamp without time zone DEFAULT now() NOT NULL
);

ALTER TABLE ONLY public.farmer_predictions FORCE ROW LEVEL SECURITY;


--
-- Name: farmer_profiles; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.farmer_profiles (
    user_id uuid NOT NULL,
    farm_size character varying(50),
    location character varying(255),
    state character varying(100),
    lga character varying(100),
    latitude real,
    longitude real,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    region_id uuid,
    nin character varying(50),
    gender character varying(20),
    date_of_birth timestamp without time zone,
    household_size integer,
    dependents integer,
    education_level character varying(100),
    land_tenure character varying(100),
    farm_photo character varying(255),
    crops jsonb,
    income_band character varying(100),
    shocks_experienced jsonb,
    support_received character varying(255),
    market_access character varying(255),
    distance_to_market real,
    vulnerability_score real,
    verification_status character varying(50) DEFAULT 'PENDING'::character varying NOT NULL,
    rejection_reason text,
    tenant_id uuid NOT NULL,
    farm_coordinates jsonb
);

ALTER TABLE ONLY public.farmer_profiles FORCE ROW LEVEL SECURITY;


--
-- Name: farmers_crops; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.farmers_crops (
    farmer_id uuid NOT NULL,
    crop_id uuid NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL
);


--
-- Name: farmers_ml_profiles; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.farmers_ml_profiles (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    farmer_id uuid NOT NULL,
    household_size integer DEFAULT 0 NOT NULL,
    household_max_education integer DEFAULT 0 NOT NULL,
    head_gender integer DEFAULT 0 NOT NULL,
    dependency_ratio real DEFAULT 0 NOT NULL,
    farming_experience_years integer DEFAULT 0 NOT NULL,
    has_extension_access boolean DEFAULT false NOT NULL,
    received_assistance boolean DEFAULT false NOT NULL,
    used_fertilizer boolean DEFAULT false NOT NULL,
    received_credit boolean DEFAULT false NOT NULL,
    has_veterinary_access boolean DEFAULT false NOT NULL,
    asset_score real DEFAULT 0 NOT NULL,
    digital_access_score real DEFAULT 0 NOT NULL,
    market_access_score real DEFAULT 0 NOT NULL,
    transport_cost real DEFAULT 0 NOT NULL,
    yield_value real DEFAULT 0 NOT NULL,
    postharvest_activity_score real DEFAULT 0 NOT NULL,
    shock_level integer DEFAULT 0 NOT NULL,
    livestock_units integer DEFAULT 0 NOT NULL,
    metadata jsonb DEFAULT '{}'::jsonb,
    survey_version integer DEFAULT 1 NOT NULL,
    last_surveyed_at timestamp without time zone,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL
);


--
-- Name: farms; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.farms (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    farmer_profile_id uuid NOT NULL,
    tenant_id uuid NOT NULL,
    farm_size character varying(255),
    latitude double precision,
    longitude double precision,
    location character varying(255),
    state character varying(255),
    lga character varying(255),
    land_tenure character varying(255),
    farm_photo text,
    crops jsonb,
    farm_coordinates jsonb,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    region_id uuid,
    photo_lat double precision,
    photo_lng double precision,
    photo_verified boolean
);

ALTER TABLE ONLY public.farms FORCE ROW LEVEL SECURITY;


--
-- Name: flyway_schema_history; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.flyway_schema_history (
    installed_rank integer NOT NULL,
    version character varying(50),
    description character varying(200) NOT NULL,
    type character varying(20) NOT NULL,
    script character varying(1000) NOT NULL,
    checksum integer,
    installed_by character varying(100) NOT NULL,
    installed_on timestamp without time zone DEFAULT now() NOT NULL,
    execution_time integer NOT NULL,
    success boolean NOT NULL
);


--
-- Name: interventions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.interventions (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    tenant_id uuid,
    title character varying(255) NOT NULL,
    region_id uuid,
    extension_worker_id uuid,
    type character varying(100) NOT NULL,
    status character varying(50) DEFAULT 'pending'::character varying NOT NULL,
    scheduled_date date,
    notes text,
    outcome text,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    CONSTRAINT interventions_status_check CHECK (((status)::text = ANY ((ARRAY['pending'::character varying, 'in_progress'::character varying, 'completed'::character varying, 'cancelled'::character varying])::text[])))
);

ALTER TABLE ONLY public.interventions FORCE ROW LEVEL SECURITY;


--
-- Name: modules; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.modules (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    name character varying(100) NOT NULL,
    description character varying(255),
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL
);


--
-- Name: notification_outbox; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.notification_outbox (
    id uuid NOT NULL,
    tenant_id uuid NOT NULL,
    user_id uuid,
    event_type text NOT NULL,
    channel text NOT NULL,
    destination text,
    subject text,
    body text NOT NULL,
    payload jsonb,
    status text DEFAULT 'PENDING'::text NOT NULL,
    attempts smallint DEFAULT 0 NOT NULL,
    next_attempt_at timestamp with time zone DEFAULT now() NOT NULL,
    last_error text,
    provider_message_id text,
    dedupe_key text NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL,
    from_name text,
    reply_to text
);

ALTER TABLE ONLY public.notification_outbox FORCE ROW LEVEL SECURITY;


--
-- Name: notifications; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.notifications (
    id uuid NOT NULL,
    tenant_id uuid NOT NULL,
    user_id uuid NOT NULL,
    event_type text NOT NULL,
    severity text DEFAULT 'info'::text NOT NULL,
    title text NOT NULL,
    body text NOT NULL,
    link text,
    payload jsonb,
    read_at timestamp with time zone,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    dedupe_key text NOT NULL,
    CONSTRAINT notifications_severity_check CHECK ((severity = ANY (ARRAY['info'::text, 'success'::text, 'warning'::text, 'critical'::text])))
);

ALTER TABLE ONLY public.notifications FORCE ROW LEVEL SECURITY;


--
-- Name: office_user_profiles; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.office_user_profiles (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    user_id uuid NOT NULL,
    employee_code character varying(50),
    job_title character varying(100),
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    department character varying(100),
    designation character varying(100),
    tenant_id uuid NOT NULL
);

ALTER TABLE ONLY public.office_user_profiles FORCE ROW LEVEL SECURITY;


--
-- Name: permissions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.permissions (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    name character varying(100) NOT NULL,
    description character varying(255),
    created_at timestamp without time zone DEFAULT now() NOT NULL
);


--
-- Name: reference_counters; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.reference_counters (
    tenant_id uuid NOT NULL,
    population character varying(16) NOT NULL,
    last_seq bigint DEFAULT 0 NOT NULL
);

ALTER TABLE ONLY public.reference_counters FORCE ROW LEVEL SECURITY;


--
-- Name: regions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.regions (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    name character varying(255) NOT NULL,
    district character varying(255) NOT NULL,
    latitude numeric(10,7) NOT NULL,
    longitude numeric(10,7) NOT NULL,
    area_hectares integer NOT NULL,
    farmers_count integer NOT NULL
);


--
-- Name: role_permissions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.role_permissions (
    role_id uuid NOT NULL,
    permission_id uuid NOT NULL
);


--
-- Name: roles; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.roles (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    tenant_id uuid NOT NULL,
    name character varying(100) NOT NULL,
    description character varying(255),
    created_at timestamp without time zone DEFAULT now() NOT NULL
);

ALTER TABLE ONLY public.roles FORCE ROW LEVEL SECURITY;


--
-- Name: sentinel_tile_cache; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.sentinel_tile_cache (
    z integer NOT NULL,
    x integer NOT NULL,
    y integer NOT NULL,
    layer character varying(20) NOT NULL,
    date_key character varying(10) NOT NULL,
    png bytea NOT NULL,
    created_at timestamp without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL
);


--
-- Name: specialties; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.specialties (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    name character varying(100) NOT NULL,
    description character varying(255),
    created_at timestamp without time zone DEFAULT now() NOT NULL
);


--
-- Name: tenant_settings; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.tenant_settings (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    tenant_id uuid NOT NULL,
    organization_name text DEFAULT 'Acme AgriTech Corp'::text NOT NULL,
    support_email text DEFAULT 'support@example.com'::text NOT NULL,
    timezone text DEFAULT 'UTC'::text NOT NULL,
    min_risk_score integer DEFAULT 0 NOT NULL,
    ndvi_drought_threshold real DEFAULT 0.3 NOT NULL,
    rainfall_deficit_threshold real DEFAULT 20 NOT NULL,
    pest_pressure_alert_level real DEFAULT 0.5 NOT NULL,
    auto_escalate_after_hrs integer DEFAULT 24 NOT NULL,
    sms_alerts_enabled boolean DEFAULT true NOT NULL,
    email_digest_enabled boolean DEFAULT true NOT NULL,
    critical_push_enabled boolean DEFAULT true NOT NULL,
    weekly_report_enabled boolean DEFAULT true NOT NULL,
    cc_alert_emails text DEFAULT ''::text NOT NULL,
    require_2fa boolean DEFAULT false NOT NULL,
    session_timeout_mins integer DEFAULT 60 NOT NULL,
    audit_logging_enabled boolean DEFAULT true NOT NULL,
    primary_satellite_provider text DEFAULT 'Sentinel-2'::text NOT NULL,
    icpac_weather_api_enabled boolean DEFAULT true NOT NULL,
    iot_sensor_network_enabled boolean DEFAULT false NOT NULL,
    kobo_collect_webhook_enabled boolean DEFAULT false NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    auto_approve_farmers boolean DEFAULT false NOT NULL,
    high_risk_threshold integer DEFAULT 70 NOT NULL
);

ALTER TABLE ONLY public.tenant_settings FORCE ROW LEVEL SECURITY;


--
-- Name: tenants; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.tenants (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    name character varying(255) NOT NULL,
    slug character varying(255) NOT NULL,
    status public.tenant_status DEFAULT 'ACTIVE'::public.tenant_status NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    type public.tenant_type DEFAULT 'COMPANY'::public.tenant_type NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    code character varying(6) NOT NULL,
    email text,
    location text
);


--
-- Name: COLUMN tenants.status; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.tenants.status IS 'ACTIVE = usable. PENDING = self-registered, awaiting platform-owner approval (users cannot log in). REJECTED = approval refused. SUSPENDED = disabled after the fact. DELETED = soft-deleted.';


--
-- Name: uploaded_media; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.uploaded_media (
    storage_key text NOT NULL,
    tenant_id uuid NOT NULL,
    kind character varying(32) NOT NULL,
    content_type character varying(128) NOT NULL,
    size_bytes bigint NOT NULL,
    original_name text,
    exif_lat double precision,
    exif_lng double precision,
    taken_at timestamp without time zone,
    promoted boolean DEFAULT false NOT NULL,
    created_by uuid,
    created_at timestamp without time zone DEFAULT now() NOT NULL
);

ALTER TABLE ONLY public.uploaded_media FORCE ROW LEVEL SECURITY;


--
-- Name: user_activity_logs; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.user_activity_logs (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    user_id uuid,
    tenant_id uuid,
    action character varying(100) NOT NULL,
    resource character varying(100) NOT NULL,
    feature_key character varying(100),
    resource_id character varying(255),
    details jsonb,
    status character varying(20) DEFAULT 'SUCCESS'::character varying NOT NULL,
    ip_address character varying(45),
    user_agent character varying(500),
    created_at timestamp with time zone DEFAULT now() NOT NULL
);

ALTER TABLE ONLY public.user_activity_logs FORCE ROW LEVEL SECURITY;


--
-- Name: COLUMN user_activity_logs.tenant_id; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.user_activity_logs.tenant_id IS 'Never null for rows written after V37: AuditLogServiceImpl refuses an unresolvable tenant. The 15 null rows predate that and are reachable only under platform scope.';


--
-- Name: user_invite_tokens; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.user_invite_tokens (
    id uuid NOT NULL,
    tenant_id uuid NOT NULL,
    user_id uuid NOT NULL,
    token_hash text NOT NULL,
    purpose text NOT NULL,
    expires_at timestamp with time zone NOT NULL,
    used_at timestamp with time zone,
    created_by uuid,
    created_at timestamp with time zone DEFAULT now() NOT NULL
);

ALTER TABLE ONLY public.user_invite_tokens FORCE ROW LEVEL SECURITY;


--
-- Name: user_roles; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.user_roles (
    user_id uuid NOT NULL,
    role_id uuid NOT NULL,
    created_at timestamp without time zone DEFAULT now() NOT NULL
);


--
-- Name: user_sessions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.user_sessions (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    user_id uuid NOT NULL,
    tenant_id uuid NOT NULL,
    refresh_token_hash character varying(255),
    ip_address character varying(45),
    user_agent character varying(500),
    is_revoked boolean DEFAULT false NOT NULL,
    last_active_at timestamp with time zone DEFAULT now() NOT NULL,
    expires_at timestamp with time zone NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    updated_at timestamp with time zone DEFAULT now() NOT NULL
);

ALTER TABLE ONLY public.user_sessions FORCE ROW LEVEL SECURITY;


--
-- Name: users; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.users (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    tenant_id uuid NOT NULL,
    first_name character varying(255) NOT NULL,
    last_name character varying(255) NOT NULL,
    email character varying(255),
    phone character varying(20) NOT NULL,
    address character varying(255),
    created_at timestamp without time zone DEFAULT now() NOT NULL,
    updated_at timestamp without time zone DEFAULT now() NOT NULL,
    password_hash character varying(255) NOT NULL,
    status character varying(20) DEFAULT 'active'::character varying NOT NULL,
    created_by uuid,
    state character varying(255),
    lga character varying(255),
    profile_picture text,
    reference_no text
);

ALTER TABLE ONLY public.users FORCE ROW LEVEL SECURITY;


--
-- Name: weather_snapshots; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.weather_snapshots (
    id uuid DEFAULT gen_random_uuid() NOT NULL,
    latitude double precision NOT NULL,
    longitude double precision NOT NULL,
    temperature_c double precision NOT NULL,
    humidity_percent double precision NOT NULL,
    rainfall_mm double precision NOT NULL,
    wind_speed_kmh double precision NOT NULL,
    soil_moisture_percent double precision DEFAULT 42.5 NOT NULL,
    soil_temperature_c double precision DEFAULT 24.2 NOT NULL,
    soil_type character varying(100) DEFAULT 'Loamy Clay'::character varying NOT NULL,
    ph_level double precision DEFAULT 6.8 NOT NULL,
    nitrogen_ppm double precision DEFAULT 140.0 NOT NULL,
    phosphorus_ppm double precision DEFAULT 35.0 NOT NULL,
    potassium_ppm double precision DEFAULT 180.0 NOT NULL,
    recorded_at timestamp without time zone DEFAULT CURRENT_TIMESTAMP
);


--
-- Name: worker_locations; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.worker_locations (
    tenant_id uuid NOT NULL,
    user_id uuid NOT NULL,
    shift_id uuid NOT NULL,
    latitude double precision NOT NULL,
    longitude double precision NOT NULL,
    accuracy_m real,
    speed_mps real,
    heading_deg real,
    battery_pct smallint,
    recorded_at timestamp with time zone NOT NULL,
    received_at timestamp with time zone DEFAULT now() NOT NULL
)
PARTITION BY RANGE (recorded_at);

ALTER TABLE ONLY public.worker_locations FORCE ROW LEVEL SECURITY;


--
-- Name: TABLE worker_locations; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON TABLE public.worker_locations IS 'Raw GPS fixes from extension workers on shift. Retention: 90 days, enforced by dropping whole partitions (FieldRetentionJob).';


--
-- Name: worker_locations_2026_08; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.worker_locations_2026_08 (
    tenant_id uuid NOT NULL,
    user_id uuid NOT NULL,
    shift_id uuid NOT NULL,
    latitude double precision NOT NULL,
    longitude double precision NOT NULL,
    accuracy_m real,
    speed_mps real,
    heading_deg real,
    battery_pct smallint,
    recorded_at timestamp with time zone NOT NULL,
    received_at timestamp with time zone DEFAULT now() NOT NULL
);

ALTER TABLE ONLY public.worker_locations_2026_08 FORCE ROW LEVEL SECURITY;


--
-- Name: worker_locations_2026_09; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.worker_locations_2026_09 (
    tenant_id uuid NOT NULL,
    user_id uuid NOT NULL,
    shift_id uuid NOT NULL,
    latitude double precision NOT NULL,
    longitude double precision NOT NULL,
    accuracy_m real,
    speed_mps real,
    heading_deg real,
    battery_pct smallint,
    recorded_at timestamp with time zone NOT NULL,
    received_at timestamp with time zone DEFAULT now() NOT NULL
);

ALTER TABLE ONLY public.worker_locations_2026_09 FORCE ROW LEVEL SECURITY;


--
-- Name: worker_locations_2026_10; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.worker_locations_2026_10 (
    tenant_id uuid NOT NULL,
    user_id uuid NOT NULL,
    shift_id uuid NOT NULL,
    latitude double precision NOT NULL,
    longitude double precision NOT NULL,
    accuracy_m real,
    speed_mps real,
    heading_deg real,
    battery_pct smallint,
    recorded_at timestamp with time zone NOT NULL,
    received_at timestamp with time zone DEFAULT now() NOT NULL
);

ALTER TABLE ONLY public.worker_locations_2026_10 FORCE ROW LEVEL SECURITY;


--
-- Name: worker_shifts; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.worker_shifts (
    id uuid NOT NULL,
    tenant_id uuid NOT NULL,
    user_id uuid NOT NULL,
    started_at timestamp with time zone DEFAULT now() NOT NULL,
    ended_at timestamp with time zone,
    point_count integer DEFAULT 0 NOT NULL,
    distance_m integer DEFAULT 0 NOT NULL,
    created_at timestamp with time zone DEFAULT now() NOT NULL,
    auto_closed boolean DEFAULT false NOT NULL
);

ALTER TABLE ONLY public.worker_shifts FORCE ROW LEVEL SECURITY;


--
-- Name: COLUMN worker_shifts.auto_closed; Type: COMMENT; Schema: public; Owner: -
--

COMMENT ON COLUMN public.worker_shifts.auto_closed IS 'True when FieldRetentionJob closed this shift after it exceeded the maximum duration, rather than the worker ending it.';


--
-- Name: worker_locations_2026_08; Type: TABLE ATTACH; Schema: public; Owner: -
--

ALTER TABLE ONLY public.worker_locations ATTACH PARTITION public.worker_locations_2026_08 FOR VALUES FROM ('2026-08-01 00:00:00+00') TO ('2026-09-01 00:00:00+00');


--
-- Name: worker_locations_2026_09; Type: TABLE ATTACH; Schema: public; Owner: -
--

ALTER TABLE ONLY public.worker_locations ATTACH PARTITION public.worker_locations_2026_09 FOR VALUES FROM ('2026-09-01 00:00:00+00') TO ('2026-10-01 00:00:00+00');


--
-- Name: worker_locations_2026_10; Type: TABLE ATTACH; Schema: public; Owner: -
--

ALTER TABLE ONLY public.worker_locations ATTACH PARTITION public.worker_locations_2026_10 FOR VALUES FROM ('2026-10-01 00:00:00+00') TO ('2026-11-01 00:00:00+00');


--
-- Name: __drizzle_migrations id; Type: DEFAULT; Schema: drizzle; Owner: -
--

ALTER TABLE ONLY drizzle.__drizzle_migrations ALTER COLUMN id SET DEFAULT nextval('drizzle.__drizzle_migrations_id_seq'::regclass);


--
-- Name: __drizzle_migrations __drizzle_migrations_pkey; Type: CONSTRAINT; Schema: drizzle; Owner: -
--

ALTER TABLE ONLY drizzle.__drizzle_migrations
    ADD CONSTRAINT __drizzle_migrations_pkey PRIMARY KEY (id);


--
-- Name: alerts alerts_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.alerts
    ADD CONSTRAINT alerts_pkey PRIMARY KEY (id);


--
-- Name: crop_health crop_health_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.crop_health
    ADD CONSTRAINT crop_health_pkey PRIMARY KEY (id);


--
-- Name: crops crops_name_unique; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.crops
    ADD CONSTRAINT crops_name_unique UNIQUE (name);


--
-- Name: crops crops_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.crops
    ADD CONSTRAINT crops_pkey PRIMARY KEY (id);


--
-- Name: extension_worker_profiles extension_worker_profiles_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.extension_worker_profiles
    ADD CONSTRAINT extension_worker_profiles_pkey PRIMARY KEY (id);


--
-- Name: extension_worker_profiles extension_worker_profiles_user_id_unique; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.extension_worker_profiles
    ADD CONSTRAINT extension_worker_profiles_user_id_unique UNIQUE (user_id);


--
-- Name: extension_worker_specialties extension_worker_specialties_worker_id_specialty_id_pk; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.extension_worker_specialties
    ADD CONSTRAINT extension_worker_specialties_worker_id_specialty_id_pk PRIMARY KEY (worker_id, specialty_id);


--
-- Name: farmer_predictions farmer_predictions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.farmer_predictions
    ADD CONSTRAINT farmer_predictions_pkey PRIMARY KEY (id);


--
-- Name: farmer_profiles farmer_profiles_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.farmer_profiles
    ADD CONSTRAINT farmer_profiles_pkey PRIMARY KEY (user_id);


--
-- Name: farmers_crops farmers_crops_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.farmers_crops
    ADD CONSTRAINT farmers_crops_pkey PRIMARY KEY (farmer_id, crop_id);


--
-- Name: farmers_ml_profiles farmers_ml_profiles_farmer_id_unique; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.farmers_ml_profiles
    ADD CONSTRAINT farmers_ml_profiles_farmer_id_unique UNIQUE (farmer_id);


--
-- Name: farmers_ml_profiles farmers_ml_profiles_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.farmers_ml_profiles
    ADD CONSTRAINT farmers_ml_profiles_pkey PRIMARY KEY (id);


--
-- Name: farms farms_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.farms
    ADD CONSTRAINT farms_pkey PRIMARY KEY (id);


--
-- Name: flyway_schema_history flyway_schema_history_pk; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.flyway_schema_history
    ADD CONSTRAINT flyway_schema_history_pk PRIMARY KEY (installed_rank);


--
-- Name: interventions interventions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.interventions
    ADD CONSTRAINT interventions_pkey PRIMARY KEY (id);


--
-- Name: modules modules_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.modules
    ADD CONSTRAINT modules_pkey PRIMARY KEY (id);


--
-- Name: notification_outbox notification_outbox_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notification_outbox
    ADD CONSTRAINT notification_outbox_pkey PRIMARY KEY (id);


--
-- Name: notifications notifications_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notifications
    ADD CONSTRAINT notifications_pkey PRIMARY KEY (id);


--
-- Name: office_user_profiles office_user_profiles_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.office_user_profiles
    ADD CONSTRAINT office_user_profiles_pkey PRIMARY KEY (id);


--
-- Name: office_user_profiles office_user_profiles_user_id_unique; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.office_user_profiles
    ADD CONSTRAINT office_user_profiles_user_id_unique UNIQUE (user_id);


--
-- Name: permissions permissions_name_unique; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.permissions
    ADD CONSTRAINT permissions_name_unique UNIQUE (name);


--
-- Name: permissions permissions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.permissions
    ADD CONSTRAINT permissions_pkey PRIMARY KEY (id);


--
-- Name: reference_counters reference_counters_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.reference_counters
    ADD CONSTRAINT reference_counters_pkey PRIMARY KEY (tenant_id, population);


--
-- Name: regions regions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.regions
    ADD CONSTRAINT regions_pkey PRIMARY KEY (id);


--
-- Name: role_permissions role_permissions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.role_permissions
    ADD CONSTRAINT role_permissions_pkey PRIMARY KEY (role_id, permission_id);


--
-- Name: roles roles_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.roles
    ADD CONSTRAINT roles_pkey PRIMARY KEY (id);


--
-- Name: roles roles_tenant_name_unique; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.roles
    ADD CONSTRAINT roles_tenant_name_unique UNIQUE (tenant_id, name);


--
-- Name: sentinel_tile_cache sentinel_tile_cache_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.sentinel_tile_cache
    ADD CONSTRAINT sentinel_tile_cache_pkey PRIMARY KEY (z, x, y, layer, date_key);


--
-- Name: specialties specialties_name_unique; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.specialties
    ADD CONSTRAINT specialties_name_unique UNIQUE (name);


--
-- Name: specialties specialties_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.specialties
    ADD CONSTRAINT specialties_pkey PRIMARY KEY (id);


--
-- Name: tenant_settings tenant_settings_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.tenant_settings
    ADD CONSTRAINT tenant_settings_pkey PRIMARY KEY (id);


--
-- Name: tenant_settings tenant_settings_tenant_id_unique; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.tenant_settings
    ADD CONSTRAINT tenant_settings_tenant_id_unique UNIQUE (tenant_id);


--
-- Name: tenants tenants_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.tenants
    ADD CONSTRAINT tenants_pkey PRIMARY KEY (id);


--
-- Name: tenants tenants_slug_unique; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.tenants
    ADD CONSTRAINT tenants_slug_unique UNIQUE (slug);


--
-- Name: uploaded_media uploaded_media_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.uploaded_media
    ADD CONSTRAINT uploaded_media_pkey PRIMARY KEY (storage_key);


--
-- Name: notification_outbox uq_notification_outbox_dedupe; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notification_outbox
    ADD CONSTRAINT uq_notification_outbox_dedupe UNIQUE (dedupe_key, channel);


--
-- Name: notifications uq_notifications_dedupe; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notifications
    ADD CONSTRAINT uq_notifications_dedupe UNIQUE (user_id, dedupe_key);


--
-- Name: worker_locations uq_worker_locations_user_time; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.worker_locations
    ADD CONSTRAINT uq_worker_locations_user_time UNIQUE (user_id, recorded_at);


--
-- Name: user_activity_logs user_activity_logs_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.user_activity_logs
    ADD CONSTRAINT user_activity_logs_pkey PRIMARY KEY (id);


--
-- Name: user_invite_tokens user_invite_tokens_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.user_invite_tokens
    ADD CONSTRAINT user_invite_tokens_pkey PRIMARY KEY (id);


--
-- Name: user_invite_tokens user_invite_tokens_token_hash_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.user_invite_tokens
    ADD CONSTRAINT user_invite_tokens_token_hash_key UNIQUE (token_hash);


--
-- Name: user_roles user_roles_user_id_role_id_pk; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.user_roles
    ADD CONSTRAINT user_roles_user_id_role_id_pk PRIMARY KEY (user_id, role_id);


--
-- Name: user_sessions user_sessions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.user_sessions
    ADD CONSTRAINT user_sessions_pkey PRIMARY KEY (id);


--
-- Name: users users_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_pkey PRIMARY KEY (id);


--
-- Name: weather_snapshots weather_snapshots_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.weather_snapshots
    ADD CONSTRAINT weather_snapshots_pkey PRIMARY KEY (id);


--
-- Name: worker_locations_2026_08 worker_locations_2026_08_user_id_recorded_at_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.worker_locations_2026_08
    ADD CONSTRAINT worker_locations_2026_08_user_id_recorded_at_key UNIQUE (user_id, recorded_at);


--
-- Name: worker_locations_2026_09 worker_locations_2026_09_user_id_recorded_at_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.worker_locations_2026_09
    ADD CONSTRAINT worker_locations_2026_09_user_id_recorded_at_key UNIQUE (user_id, recorded_at);


--
-- Name: worker_locations_2026_10 worker_locations_2026_10_user_id_recorded_at_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.worker_locations_2026_10
    ADD CONSTRAINT worker_locations_2026_10_user_id_recorded_at_key UNIQUE (user_id, recorded_at);


--
-- Name: worker_shifts worker_shifts_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.worker_shifts
    ADD CONSTRAINT worker_shifts_pkey PRIMARY KEY (id);


--
-- Name: extension_worker_region_idx; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX extension_worker_region_idx ON public.extension_worker_profiles USING btree (region_id);


--
-- Name: extension_worker_user_idx; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX extension_worker_user_idx ON public.extension_worker_profiles USING btree (user_id);


--
-- Name: flyway_schema_history_s_idx; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX flyway_schema_history_s_idx ON public.flyway_schema_history USING btree (success);


--
-- Name: idx_alerts_tenant_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_alerts_tenant_status ON public.alerts USING btree (tenant_id, status);


--
-- Name: idx_extension_worker_profiles_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_extension_worker_profiles_tenant ON public.extension_worker_profiles USING btree (tenant_id);


--
-- Name: idx_farmer_predictions_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_farmer_predictions_tenant ON public.farmer_predictions USING btree (tenant_id);


--
-- Name: idx_farmer_profiles_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_farmer_profiles_tenant ON public.farmer_profiles USING btree (tenant_id);


--
-- Name: idx_farmer_profiles_tenant_vulnerability; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_farmer_profiles_tenant_vulnerability ON public.farmer_profiles USING btree (tenant_id, vulnerability_score DESC);


--
-- Name: idx_farms_farmer_profile_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_farms_farmer_profile_id ON public.farms USING btree (farmer_profile_id);


--
-- Name: idx_farms_tenant_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_farms_tenant_id ON public.farms USING btree (tenant_id);


--
-- Name: idx_modules_name; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX idx_modules_name ON public.modules USING btree (name);


--
-- Name: idx_notification_outbox_due; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_notification_outbox_due ON public.notification_outbox USING btree (next_attempt_at) WHERE (status = ANY (ARRAY['PENDING'::text, 'SENDING'::text]));


--
-- Name: idx_notification_outbox_tenant_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_notification_outbox_tenant_status ON public.notification_outbox USING btree (tenant_id, status, created_at DESC);


--
-- Name: idx_notifications_created_at; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_notifications_created_at ON public.notifications USING btree (created_at);


--
-- Name: idx_notifications_user_recent; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_notifications_user_recent ON public.notifications USING btree (user_id, created_at DESC);


--
-- Name: idx_notifications_user_unread; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_notifications_user_unread ON public.notifications USING btree (user_id, created_at DESC) WHERE (read_at IS NULL);


--
-- Name: idx_office_user_profiles_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_office_user_profiles_tenant ON public.office_user_profiles USING btree (tenant_id);


--
-- Name: idx_roles_tenant; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_roles_tenant ON public.roles USING btree (tenant_id);


--
-- Name: idx_tenants_email; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_tenants_email ON public.tenants USING btree (lower(email)) WHERE (email IS NOT NULL);


--
-- Name: idx_tenants_name; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_tenants_name ON public.tenants USING btree (name);


--
-- Name: idx_uploaded_media_gc; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_uploaded_media_gc ON public.uploaded_media USING btree (promoted, created_at);


--
-- Name: idx_user_invite_tokens_user; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_user_invite_tokens_user ON public.user_invite_tokens USING btree (user_id, purpose) WHERE (used_at IS NULL);


--
-- Name: idx_users_email; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_users_email ON public.users USING btree (email);


--
-- Name: idx_users_tenant_id; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_users_tenant_id ON public.users USING btree (tenant_id);


--
-- Name: idx_weather_snapshots_lat_lon; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_weather_snapshots_lat_lon ON public.weather_snapshots USING btree (latitude, longitude);


--
-- Name: idx_worker_locations_shift; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_worker_locations_shift ON ONLY public.worker_locations USING btree (shift_id, recorded_at);


--
-- Name: idx_worker_locations_tenant_user_time; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_worker_locations_tenant_user_time ON ONLY public.worker_locations USING btree (tenant_id, user_id, recorded_at DESC);


--
-- Name: idx_worker_shifts_tenant_started; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_worker_shifts_tenant_started ON public.worker_shifts USING btree (tenant_id, started_at DESC);


--
-- Name: interventions_region_idx; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX interventions_region_idx ON public.interventions USING btree (region_id);


--
-- Name: interventions_tenant_idx; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX interventions_tenant_idx ON public.interventions USING btree (tenant_id);


--
-- Name: interventions_tenant_scheduled_idx; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX interventions_tenant_scheduled_idx ON public.interventions USING btree (tenant_id, scheduled_date);


--
-- Name: interventions_tenant_status_idx; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX interventions_tenant_status_idx ON public.interventions USING btree (tenant_id, status);


--
-- Name: interventions_worker_idx; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX interventions_worker_idx ON public.interventions USING btree (extension_worker_id);


--
-- Name: uq_worker_shifts_open; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX uq_worker_shifts_open ON public.worker_shifts USING btree (user_id) WHERE (ended_at IS NULL);


--
-- Name: users_tenant_email_unique; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX users_tenant_email_unique ON public.users USING btree (tenant_id, email);


--
-- Name: users_tenant_phone_unique; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX users_tenant_phone_unique ON public.users USING btree (tenant_id, phone);


--
-- Name: ux_tenants_code; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_tenants_code ON public.tenants USING btree (code);


--
-- Name: ux_users_tenant_reference_no; Type: INDEX; Schema: public; Owner: -
--

CREATE UNIQUE INDEX ux_users_tenant_reference_no ON public.users USING btree (tenant_id, reference_no) WHERE (reference_no IS NOT NULL);


--
-- Name: worker_locations_2026_08_shift_id_recorded_at_idx; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX worker_locations_2026_08_shift_id_recorded_at_idx ON public.worker_locations_2026_08 USING btree (shift_id, recorded_at);


--
-- Name: worker_locations_2026_08_tenant_id_user_id_recorded_at_idx; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX worker_locations_2026_08_tenant_id_user_id_recorded_at_idx ON public.worker_locations_2026_08 USING btree (tenant_id, user_id, recorded_at DESC);


--
-- Name: worker_locations_2026_09_shift_id_recorded_at_idx; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX worker_locations_2026_09_shift_id_recorded_at_idx ON public.worker_locations_2026_09 USING btree (shift_id, recorded_at);


--
-- Name: worker_locations_2026_09_tenant_id_user_id_recorded_at_idx; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX worker_locations_2026_09_tenant_id_user_id_recorded_at_idx ON public.worker_locations_2026_09 USING btree (tenant_id, user_id, recorded_at DESC);


--
-- Name: worker_locations_2026_10_shift_id_recorded_at_idx; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX worker_locations_2026_10_shift_id_recorded_at_idx ON public.worker_locations_2026_10 USING btree (shift_id, recorded_at);


--
-- Name: worker_locations_2026_10_tenant_id_user_id_recorded_at_idx; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX worker_locations_2026_10_tenant_id_user_id_recorded_at_idx ON public.worker_locations_2026_10 USING btree (tenant_id, user_id, recorded_at DESC);


--
-- Name: worker_locations_2026_08_shift_id_recorded_at_idx; Type: INDEX ATTACH; Schema: public; Owner: -
--

ALTER INDEX public.idx_worker_locations_shift ATTACH PARTITION public.worker_locations_2026_08_shift_id_recorded_at_idx;


--
-- Name: worker_locations_2026_08_tenant_id_user_id_recorded_at_idx; Type: INDEX ATTACH; Schema: public; Owner: -
--

ALTER INDEX public.idx_worker_locations_tenant_user_time ATTACH PARTITION public.worker_locations_2026_08_tenant_id_user_id_recorded_at_idx;


--
-- Name: worker_locations_2026_08_user_id_recorded_at_key; Type: INDEX ATTACH; Schema: public; Owner: -
--

ALTER INDEX public.uq_worker_locations_user_time ATTACH PARTITION public.worker_locations_2026_08_user_id_recorded_at_key;


--
-- Name: worker_locations_2026_09_shift_id_recorded_at_idx; Type: INDEX ATTACH; Schema: public; Owner: -
--

ALTER INDEX public.idx_worker_locations_shift ATTACH PARTITION public.worker_locations_2026_09_shift_id_recorded_at_idx;


--
-- Name: worker_locations_2026_09_tenant_id_user_id_recorded_at_idx; Type: INDEX ATTACH; Schema: public; Owner: -
--

ALTER INDEX public.idx_worker_locations_tenant_user_time ATTACH PARTITION public.worker_locations_2026_09_tenant_id_user_id_recorded_at_idx;


--
-- Name: worker_locations_2026_09_user_id_recorded_at_key; Type: INDEX ATTACH; Schema: public; Owner: -
--

ALTER INDEX public.uq_worker_locations_user_time ATTACH PARTITION public.worker_locations_2026_09_user_id_recorded_at_key;


--
-- Name: worker_locations_2026_10_shift_id_recorded_at_idx; Type: INDEX ATTACH; Schema: public; Owner: -
--

ALTER INDEX public.idx_worker_locations_shift ATTACH PARTITION public.worker_locations_2026_10_shift_id_recorded_at_idx;


--
-- Name: worker_locations_2026_10_tenant_id_user_id_recorded_at_idx; Type: INDEX ATTACH; Schema: public; Owner: -
--

ALTER INDEX public.idx_worker_locations_tenant_user_time ATTACH PARTITION public.worker_locations_2026_10_tenant_id_user_id_recorded_at_idx;


--
-- Name: worker_locations_2026_10_user_id_recorded_at_key; Type: INDEX ATTACH; Schema: public; Owner: -
--

ALTER INDEX public.uq_worker_locations_user_time ATTACH PARTITION public.worker_locations_2026_10_user_id_recorded_at_key;


--
-- Name: alerts alerts_region_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.alerts
    ADD CONSTRAINT alerts_region_id_fkey FOREIGN KEY (region_id) REFERENCES public.regions(id);


--
-- Name: crop_health crop_health_crop_id_crops_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.crop_health
    ADD CONSTRAINT crop_health_crop_id_crops_id_fk FOREIGN KEY (crop_id) REFERENCES public.crops(id) ON DELETE CASCADE;


--
-- Name: crop_health crop_health_region_id_regions_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.crop_health
    ADD CONSTRAINT crop_health_region_id_regions_id_fk FOREIGN KEY (region_id) REFERENCES public.regions(id) ON DELETE CASCADE;


--
-- Name: extension_worker_profiles extension_worker_profiles_region_id_regions_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.extension_worker_profiles
    ADD CONSTRAINT extension_worker_profiles_region_id_regions_id_fk FOREIGN KEY (region_id) REFERENCES public.regions(id) ON DELETE CASCADE;


--
-- Name: extension_worker_profiles extension_worker_profiles_user_id_users_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.extension_worker_profiles
    ADD CONSTRAINT extension_worker_profiles_user_id_users_id_fk FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;


--
-- Name: extension_worker_specialties extension_worker_specialties_specialty_id_specialties_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.extension_worker_specialties
    ADD CONSTRAINT extension_worker_specialties_specialty_id_specialties_id_fk FOREIGN KEY (specialty_id) REFERENCES public.specialties(id) ON DELETE CASCADE;


--
-- Name: extension_worker_specialties extension_worker_specialties_worker_id_extension_worker_profile; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.extension_worker_specialties
    ADD CONSTRAINT extension_worker_specialties_worker_id_extension_worker_profile FOREIGN KEY (worker_id) REFERENCES public.extension_worker_profiles(id) ON DELETE CASCADE;


--
-- Name: farmer_predictions farmer_predictions_farmer_id_farmer_profiles_user_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.farmer_predictions
    ADD CONSTRAINT farmer_predictions_farmer_id_farmer_profiles_user_id_fk FOREIGN KEY (farmer_id) REFERENCES public.farmer_profiles(user_id) ON DELETE SET NULL;


--
-- Name: farmer_profiles farmer_profiles_region_id_regions_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.farmer_profiles
    ADD CONSTRAINT farmer_profiles_region_id_regions_id_fk FOREIGN KEY (region_id) REFERENCES public.regions(id);


--
-- Name: farmer_profiles farmer_profiles_user_id_users_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.farmer_profiles
    ADD CONSTRAINT farmer_profiles_user_id_users_id_fk FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;


--
-- Name: farmers_crops farmers_crops_crop_id_crops_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.farmers_crops
    ADD CONSTRAINT farmers_crops_crop_id_crops_id_fk FOREIGN KEY (crop_id) REFERENCES public.crops(id) ON DELETE CASCADE;


--
-- Name: farmers_crops farmers_crops_farmer_id_farmer_profiles_user_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.farmers_crops
    ADD CONSTRAINT farmers_crops_farmer_id_farmer_profiles_user_id_fk FOREIGN KEY (farmer_id) REFERENCES public.farmer_profiles(user_id) ON DELETE CASCADE;


--
-- Name: farmers_ml_profiles farmers_ml_profiles_farmer_id_farmer_profiles_user_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.farmers_ml_profiles
    ADD CONSTRAINT farmers_ml_profiles_farmer_id_farmer_profiles_user_id_fk FOREIGN KEY (farmer_id) REFERENCES public.farmer_profiles(user_id) ON DELETE CASCADE;


--
-- Name: farms farms_farmer_profile_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.farms
    ADD CONSTRAINT farms_farmer_profile_id_fkey FOREIGN KEY (farmer_profile_id) REFERENCES public.farmer_profiles(user_id) ON DELETE CASCADE;


--
-- Name: farms farms_region_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.farms
    ADD CONSTRAINT farms_region_id_fkey FOREIGN KEY (region_id) REFERENCES public.regions(id);


--
-- Name: extension_worker_profiles fk_extension_worker_profiles_tenant; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.extension_worker_profiles
    ADD CONSTRAINT fk_extension_worker_profiles_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);


--
-- Name: farmer_predictions fk_farmer_predictions_tenant; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.farmer_predictions
    ADD CONSTRAINT fk_farmer_predictions_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);


--
-- Name: farmer_profiles fk_farmer_profiles_tenant; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.farmer_profiles
    ADD CONSTRAINT fk_farmer_profiles_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);


--
-- Name: office_user_profiles fk_office_user_profiles_tenant; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.office_user_profiles
    ADD CONSTRAINT fk_office_user_profiles_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);


--
-- Name: interventions interventions_extension_worker_id_users_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.interventions
    ADD CONSTRAINT interventions_extension_worker_id_users_id_fk FOREIGN KEY (extension_worker_id) REFERENCES public.users(id) ON DELETE SET NULL;


--
-- Name: interventions interventions_region_id_regions_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.interventions
    ADD CONSTRAINT interventions_region_id_regions_id_fk FOREIGN KEY (region_id) REFERENCES public.regions(id) ON DELETE SET NULL;


--
-- Name: interventions interventions_tenant_id_tenants_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.interventions
    ADD CONSTRAINT interventions_tenant_id_tenants_id_fk FOREIGN KEY (tenant_id) REFERENCES public.tenants(id) ON DELETE CASCADE;


--
-- Name: notification_outbox notification_outbox_tenant_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notification_outbox
    ADD CONSTRAINT notification_outbox_tenant_id_fkey FOREIGN KEY (tenant_id) REFERENCES public.tenants(id) ON DELETE CASCADE;


--
-- Name: notification_outbox notification_outbox_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notification_outbox
    ADD CONSTRAINT notification_outbox_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;


--
-- Name: notifications notifications_tenant_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notifications
    ADD CONSTRAINT notifications_tenant_id_fkey FOREIGN KEY (tenant_id) REFERENCES public.tenants(id) ON DELETE CASCADE;


--
-- Name: notifications notifications_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.notifications
    ADD CONSTRAINT notifications_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;


--
-- Name: office_user_profiles office_user_profiles_user_id_users_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.office_user_profiles
    ADD CONSTRAINT office_user_profiles_user_id_users_id_fk FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;


--
-- Name: role_permissions role_permissions_permission_id_permissions_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.role_permissions
    ADD CONSTRAINT role_permissions_permission_id_permissions_id_fk FOREIGN KEY (permission_id) REFERENCES public.permissions(id) ON DELETE CASCADE;


--
-- Name: role_permissions role_permissions_role_id_roles_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.role_permissions
    ADD CONSTRAINT role_permissions_role_id_roles_id_fk FOREIGN KEY (role_id) REFERENCES public.roles(id) ON DELETE CASCADE;


--
-- Name: roles roles_tenant_id_tenants_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.roles
    ADD CONSTRAINT roles_tenant_id_tenants_id_fk FOREIGN KEY (tenant_id) REFERENCES public.tenants(id) ON DELETE CASCADE;


--
-- Name: tenant_settings tenant_settings_tenant_id_tenants_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.tenant_settings
    ADD CONSTRAINT tenant_settings_tenant_id_tenants_id_fk FOREIGN KEY (tenant_id) REFERENCES public.tenants(id) ON DELETE CASCADE;


--
-- Name: user_activity_logs user_activity_logs_tenant_id_tenants_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.user_activity_logs
    ADD CONSTRAINT user_activity_logs_tenant_id_tenants_id_fk FOREIGN KEY (tenant_id) REFERENCES public.tenants(id) ON DELETE CASCADE;


--
-- Name: user_activity_logs user_activity_logs_user_id_users_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.user_activity_logs
    ADD CONSTRAINT user_activity_logs_user_id_users_id_fk FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE SET NULL;


--
-- Name: user_invite_tokens user_invite_tokens_created_by_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.user_invite_tokens
    ADD CONSTRAINT user_invite_tokens_created_by_fkey FOREIGN KEY (created_by) REFERENCES public.users(id) ON DELETE SET NULL;


--
-- Name: user_invite_tokens user_invite_tokens_tenant_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.user_invite_tokens
    ADD CONSTRAINT user_invite_tokens_tenant_id_fkey FOREIGN KEY (tenant_id) REFERENCES public.tenants(id) ON DELETE CASCADE;


--
-- Name: user_invite_tokens user_invite_tokens_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.user_invite_tokens
    ADD CONSTRAINT user_invite_tokens_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;


--
-- Name: user_roles user_roles_role_id_roles_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.user_roles
    ADD CONSTRAINT user_roles_role_id_roles_id_fk FOREIGN KEY (role_id) REFERENCES public.roles(id) ON DELETE CASCADE;


--
-- Name: user_roles user_roles_user_id_users_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.user_roles
    ADD CONSTRAINT user_roles_user_id_users_id_fk FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;


--
-- Name: user_sessions user_sessions_tenant_id_tenants_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.user_sessions
    ADD CONSTRAINT user_sessions_tenant_id_tenants_id_fk FOREIGN KEY (tenant_id) REFERENCES public.tenants(id) ON DELETE CASCADE;


--
-- Name: user_sessions user_sessions_user_id_users_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.user_sessions
    ADD CONSTRAINT user_sessions_user_id_users_id_fk FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;


--
-- Name: users users_tenant_id_tenants_id_fk; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.users
    ADD CONSTRAINT users_tenant_id_tenants_id_fk FOREIGN KEY (tenant_id) REFERENCES public.tenants(id) ON DELETE CASCADE;


--
-- Name: worker_shifts worker_shifts_tenant_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.worker_shifts
    ADD CONSTRAINT worker_shifts_tenant_id_fkey FOREIGN KEY (tenant_id) REFERENCES public.tenants(id) ON DELETE CASCADE;


--
-- Name: worker_shifts worker_shifts_user_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.worker_shifts
    ADD CONSTRAINT worker_shifts_user_id_fkey FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE CASCADE;


--
-- Name: alerts; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.alerts ENABLE ROW LEVEL SECURITY;

--
-- Name: alerts alerts_tenant_isolation; Type: POLICY; Schema: public; Owner: -
--

CREATE POLICY alerts_tenant_isolation ON public.alerts USING (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope())) WITH CHECK (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope()));


--
-- Name: extension_worker_profiles; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.extension_worker_profiles ENABLE ROW LEVEL SECURITY;

--
-- Name: extension_worker_profiles extension_worker_profiles_tenant_isolation; Type: POLICY; Schema: public; Owner: -
--

CREATE POLICY extension_worker_profiles_tenant_isolation ON public.extension_worker_profiles USING (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope())) WITH CHECK (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope()));


--
-- Name: farmer_predictions; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.farmer_predictions ENABLE ROW LEVEL SECURITY;

--
-- Name: farmer_predictions farmer_predictions_tenant_isolation; Type: POLICY; Schema: public; Owner: -
--

CREATE POLICY farmer_predictions_tenant_isolation ON public.farmer_predictions USING (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope())) WITH CHECK (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope()));


--
-- Name: farmer_profiles; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.farmer_profiles ENABLE ROW LEVEL SECURITY;

--
-- Name: farmer_profiles farmer_profiles_tenant_isolation; Type: POLICY; Schema: public; Owner: -
--

CREATE POLICY farmer_profiles_tenant_isolation ON public.farmer_profiles USING (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope())) WITH CHECK (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope()));


--
-- Name: farms; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.farms ENABLE ROW LEVEL SECURITY;

--
-- Name: farms farms_tenant_isolation; Type: POLICY; Schema: public; Owner: -
--

CREATE POLICY farms_tenant_isolation ON public.farms USING (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope())) WITH CHECK (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope()));


--
-- Name: interventions; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.interventions ENABLE ROW LEVEL SECURITY;

--
-- Name: interventions interventions_tenant_isolation; Type: POLICY; Schema: public; Owner: -
--

CREATE POLICY interventions_tenant_isolation ON public.interventions USING (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope())) WITH CHECK (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope()));


--
-- Name: notification_outbox; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.notification_outbox ENABLE ROW LEVEL SECURITY;

--
-- Name: notification_outbox notification_outbox_tenant_isolation; Type: POLICY; Schema: public; Owner: -
--

CREATE POLICY notification_outbox_tenant_isolation ON public.notification_outbox USING (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope())) WITH CHECK (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope()));


--
-- Name: notifications; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.notifications ENABLE ROW LEVEL SECURITY;

--
-- Name: notifications notifications_tenant_isolation; Type: POLICY; Schema: public; Owner: -
--

CREATE POLICY notifications_tenant_isolation ON public.notifications USING (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope())) WITH CHECK (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope()));


--
-- Name: office_user_profiles; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.office_user_profiles ENABLE ROW LEVEL SECURITY;

--
-- Name: office_user_profiles office_user_profiles_tenant_isolation; Type: POLICY; Schema: public; Owner: -
--

CREATE POLICY office_user_profiles_tenant_isolation ON public.office_user_profiles USING (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope())) WITH CHECK (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope()));


--
-- Name: reference_counters; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.reference_counters ENABLE ROW LEVEL SECURITY;

--
-- Name: reference_counters reference_counters_tenant_isolation; Type: POLICY; Schema: public; Owner: -
--

CREATE POLICY reference_counters_tenant_isolation ON public.reference_counters USING (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope())) WITH CHECK (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope()));


--
-- Name: roles; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.roles ENABLE ROW LEVEL SECURITY;

--
-- Name: roles roles_tenant_isolation; Type: POLICY; Schema: public; Owner: -
--

CREATE POLICY roles_tenant_isolation ON public.roles USING (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope())) WITH CHECK (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope()));


--
-- Name: tenant_settings; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.tenant_settings ENABLE ROW LEVEL SECURITY;

--
-- Name: tenant_settings tenant_settings_tenant_isolation; Type: POLICY; Schema: public; Owner: -
--

CREATE POLICY tenant_settings_tenant_isolation ON public.tenant_settings USING (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope())) WITH CHECK (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope()));


--
-- Name: uploaded_media; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.uploaded_media ENABLE ROW LEVEL SECURITY;

--
-- Name: uploaded_media uploaded_media_tenant_isolation; Type: POLICY; Schema: public; Owner: -
--

CREATE POLICY uploaded_media_tenant_isolation ON public.uploaded_media USING (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope())) WITH CHECK (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope()));


--
-- Name: user_activity_logs; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.user_activity_logs ENABLE ROW LEVEL SECURITY;

--
-- Name: user_activity_logs user_activity_logs_tenant_isolation; Type: POLICY; Schema: public; Owner: -
--

CREATE POLICY user_activity_logs_tenant_isolation ON public.user_activity_logs USING (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope())) WITH CHECK (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope()));


--
-- Name: user_invite_tokens; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.user_invite_tokens ENABLE ROW LEVEL SECURITY;

--
-- Name: user_invite_tokens user_invite_tokens_tenant_isolation; Type: POLICY; Schema: public; Owner: -
--

CREATE POLICY user_invite_tokens_tenant_isolation ON public.user_invite_tokens USING (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope())) WITH CHECK (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope()));


--
-- Name: user_sessions; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.user_sessions ENABLE ROW LEVEL SECURITY;

--
-- Name: user_sessions user_sessions_tenant_isolation; Type: POLICY; Schema: public; Owner: -
--

CREATE POLICY user_sessions_tenant_isolation ON public.user_sessions USING (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope())) WITH CHECK (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope()));


--
-- Name: users; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.users ENABLE ROW LEVEL SECURITY;

--
-- Name: users users_tenant_isolation; Type: POLICY; Schema: public; Owner: -
--

CREATE POLICY users_tenant_isolation ON public.users USING (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope())) WITH CHECK (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope()));


--
-- Name: worker_locations; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.worker_locations ENABLE ROW LEVEL SECURITY;

--
-- Name: worker_locations_2026_08; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.worker_locations_2026_08 ENABLE ROW LEVEL SECURITY;

--
-- Name: worker_locations_2026_09; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.worker_locations_2026_09 ENABLE ROW LEVEL SECURITY;

--
-- Name: worker_locations_2026_10; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.worker_locations_2026_10 ENABLE ROW LEVEL SECURITY;

--
-- Name: worker_locations worker_locations_tenant_isolation; Type: POLICY; Schema: public; Owner: -
--

CREATE POLICY worker_locations_tenant_isolation ON public.worker_locations USING (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope())) WITH CHECK (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope()));


--
-- Name: worker_shifts; Type: ROW SECURITY; Schema: public; Owner: -
--

ALTER TABLE public.worker_shifts ENABLE ROW LEVEL SECURITY;

--
-- Name: worker_shifts worker_shifts_tenant_isolation; Type: POLICY; Schema: public; Owner: -
--

CREATE POLICY worker_shifts_tenant_isolation ON public.worker_shifts USING (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope())) WITH CHECK (((tenant_id = public.app_current_tenant()) OR public.app_platform_scope()));


--
-- PostgreSQL database dump complete
--




-- What production has already applied, so Flyway runs only what is under test.
--
-- PostgreSQL database dump
--


-- Dumped from database version 17.11
-- Dumped by pg_dump version 17.11

SET statement_timeout = 0;
SET lock_timeout = 0;
SET idle_in_transaction_session_timeout = 0;
SET transaction_timeout = 0;
SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SELECT pg_catalog.set_config('search_path', '', false);
SET check_function_bodies = false;
SET xmloption = content;
SET client_min_messages = warning;
SET row_security = off;

--
-- Data for Name: flyway_schema_history; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (1, '1', 'agrotech schema as created by Nest/Drizzle (pre-Kotlin cutover)', 'BASELINE', 'agrotech schema as created by Nest/Drizzle (pre-Kotlin cutover)', NULL, 'postgres', '2026-07-25 15:28:50.880449', 0, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (2, '2', 'weather snapshots', 'SQL', 'V2__weather_snapshots.sql', 672207791, 'postgres', '2026-07-25 18:32:15.913238', 14, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (3, '3', 'authenticate user function', 'SQL', 'V3__authenticate_user_function.sql', -702237826, 'postgres', '2026-07-25 23:43:14.204582', 19, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (4, '4', 'get current user profile function', 'SQL', 'V4__get_current_user_profile_function.sql', -1438058906, 'postgres', '2026-07-26 00:02:01.432854', 8, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (5, '5', 'direct tenant scoping', 'SQL', 'V5__direct_tenant_scoping.sql', 1352893164, 'postgres', '2026-07-26 19:06:34.77644', 57, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (6, '6', 'scope user profile function by tenant', 'SQL', 'V6__scope_user_profile_function_by_tenant.sql', 1678003134, 'postgres', '2026-07-26 19:06:34.855051', 11, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (7, '7', 'seed nigeria regions', 'SQL', 'V7__seed_nigeria_regions.sql', 1096494417, 'postgres', '2026-07-27 01:30:32.870815', 356, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (8, '8', 'sentinel tile cache', 'SQL', 'V8__sentinel_tile_cache.sql', -1172241855, 'postgres', '2026-07-30 14:45:04.646895', 36, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (9, '9', 'backfill intervention tenant id', 'SQL', 'V9__backfill_intervention_tenant_id.sql', 616700364, 'postgres', '2026-07-30 16:16:09.333224', 41, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (10, '10', 'alerts table', 'SQL', 'V10__alerts_table.sql', 198982446, 'postgres', '2026-07-30 16:16:09.426819', 36, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (11, '11', 'seed platform modules', 'SQL', 'V11__seed_platform_modules.sql', 1470265598, 'postgres', '2026-07-31 15:02:25.332529', 82, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (12, '12', 'granular farmer permissions', 'SQL', 'V12__granular_farmer_permissions.sql', -1057276397, 'postgres', '2026-07-31 16:31:51.831021', 87, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (13, '13', 'add farm coordinates', 'SQL', 'V13__add_farm_coordinates.sql', 15345945, 'postgres', '2026-08-01 00:26:25.957572', 36, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (14, '14', 'create farms table', 'SQL', 'V14__create_farms_table.sql', -391902835, 'postgres', '2026-08-01 11:45:52.491607', 59, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (15, '15', 'migrate farm data', 'SQL', 'V15__migrate_farm_data.sql', 1014238743, 'postgres', '2026-08-01 11:45:52.578555', 9, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (16, '16', 'move region id to farms', 'SQL', 'V16__move_region_id_to_farms.sql', -904033741, 'postgres', '2026-08-01 15:10:55.636837', 54, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (17, '17', 'add structured address to users', 'SQL', 'V17__add_structured_address_to_users.sql', -1649648297, 'postgres', '2026-08-01 15:45:59.544957', 18, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (18, '18', 'backfill farm region from state', 'SQL', 'V18__backfill_farm_region_from_state.sql', -1212464356, 'postgres', '2026-08-03 19:08:54.714466', 35, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (19, '19', 'uploaded media and farm photo verification', 'SQL', 'V19__uploaded_media_and_farm_photo_verification.sql', 1507187560, 'postgres', '2026-08-03 21:55:09.325219', 58, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (20, '20', 'add user profile picture', 'SQL', 'V20__add_user_profile_picture.sql', 1584456482, 'postgres', '2026-08-03 21:55:09.410821', 29, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (21, '21', 'reconcile approved disabled farmers', 'SQL', 'V21__reconcile_approved_disabled_farmers.sql', 261030868, 'postgres', '2026-08-04 18:55:40.798998', 16, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (23, '23', 'add user reference no', 'SQL', 'V23__add_user_reference_no.sql', -1840421634, 'postgres', '2026-08-04 20:15:18.879504', 8, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (24, '24', 'reference no in current user profile', 'SQL', 'V24__reference_no_in_current_user_profile.sql', -1381822721, 'postgres', '2026-08-04 20:21:04.473192', 11, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (22, '22', 'add tenant code', 'SQL', 'V22__add_tenant_code.sql', 907349856, 'postgres', '2026-08-04 20:06:15.712435', 17, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (25, '25', 'field tracking', 'SQL', 'V25__field_tracking.sql', 93231346, 'postgres', '2026-08-07 18:45:18.5402', 136, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (26, '26', 'shift auto close', 'SQL', 'V26__shift_auto_close.sql', -688729343, 'postgres', '2026-08-07 19:57:17.449003', 35, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (27, '27', 'tenant pending status', 'SQL', 'V27__tenant_pending_status.sql', -1873921680, 'postgres', '2026-08-08 10:28:17.382226', 33, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (28, '28', 'per tenant roles', 'SQL', 'V28__per_tenant_roles.sql', 40717944, 'postgres', '2026-08-08 10:28:17.515095', 34, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (29, '29', 'notifications', 'SQL', 'V29__notifications.sql', 1753678385, 'postgres', '2026-08-08 10:28:17.588363', 48, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (30, '30', 'tenant contact details', 'SQL', 'V30__tenant_contact_details.sql', 699882055, 'postgres', '2026-08-10 02:56:10.035767', 81, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (31, '31', 'app role', 'SQL', 'V31__app_role.sql', 1212353084, 'postgres', '2026-08-17 03:35:36.31145', 100, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (32, '32', 'rls interventions', 'SQL', 'V32__rls_interventions.sql', 1315290330, 'postgres', '2026-08-17 03:35:36.593798', 47, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (33, '33', 'rls profile tables', 'SQL', 'V33__rls_profile_tables.sql', -1942917430, 'postgres', '2026-08-17 03:35:36.689411', 39, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (34, '34', 'rls farmer tables', 'SQL', 'V34__rls_farmer_tables.sql', -1585288998, 'postgres', '2026-08-17 03:35:36.801059', 27, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (35, '35', 'app role login', 'SQL', 'V35__app_role_login.sql', -1623100749, 'postgres', '2026-08-17 03:35:36.882163', 47, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (36, '36', 'rls remaining tables', 'SQL', 'V36__rls_remaining_tables.sql', 583259711, 'postgres', '2026-08-17 03:35:36.99324', 91, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (37, '37', 'rls audit no null tenant', 'SQL', 'V37__rls_audit_no_null_tenant.sql', -1142202512, 'postgres', '2026-08-17 03:35:37.131048', 30, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (38, '38', 'intervention lifecycle', 'SQL', 'V38__intervention_lifecycle.sql', -320322202, 'postgres', '2026-08-17 03:35:37.205528', 124, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (39, '39', 'notification inbox', 'SQL', 'V39__notification_inbox.sql', 1926341346, 'postgres', '2026-08-17 03:35:37.360812', 54, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (40, '40', 'farmer predictions platform scope', 'SQL', 'V40__farmer_predictions_platform_scope.sql', -1073559701, 'postgres', '2026-08-17 03:35:37.439337', 10, true);
INSERT INTO public.flyway_schema_history (installed_rank, version, description, type, script, checksum, installed_by, installed_on, execution_time, success) VALUES (41, '41', 'remaining tables platform scope', 'SQL', 'V41__remaining_tables_platform_scope.sql', -1366322712, 'postgres', '2026-08-17 03:35:37.475789', 21, true);


--
-- PostgreSQL database dump complete
--



