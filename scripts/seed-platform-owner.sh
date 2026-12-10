#!/usr/bin/env bash
# Give the platform owner a password you know, so somebody can actually sign in to the console.
#
# ## Why this is a script and not application code
#
# The obvious alternatives are both worse:
#
#   * A Flyway migration with a baked-in hash. Migrations run everywhere, so that plants an account
#     with a publicly-known password into production the first time anyone deploys. Nobody would
#     write that on purpose; people write it by writing "a seed migration" and not thinking about
#     where migrations run.
#   * A Spring seeder gated on the dev profile. Safer, but it ships in the jar, and the only thing
#     between it and production is one environment variable being what you expect.
#
# A script ships nothing and runs only when a human runs it. It cannot fire on deploy, on startup,
# or on a profile being misread.
#
# ## What it does
#
# Idempotent. Ensures the PLATFORM tenant exists, ensures the account exists in it, sets the
# password, and grants OWNER and SUPER_ADMIN — the two roles Authz.PLATFORM_OWNERS accepts. Run it
# twice and the second run just resets the password.
#
# ## Usage
#
#   scripts/seed-platform-owner.sh                          # prompts for everything
#   PLATFORM_OWNER_EMAIL=me@example.com scripts/seed-platform-owner.sh
#
# The password is read from a prompt, or from PLATFORM_OWNER_PASSWORD. It is deliberately NOT an
# argument: arguments land in shell history and are visible in `ps` to every user on the box.

set -euo pipefail

DB_URL="${DATABASE_URL:-postgresql://postgres:postgres@localhost:5432/agrotech}"
EMAIL="${PLATFORM_OWNER_EMAIL:-}"
PHONE="${PLATFORM_OWNER_PHONE:-}"
FIRST="${PLATFORM_OWNER_FIRST_NAME:-Platform}"
LAST="${PLATFORM_OWNER_LAST_NAME:-Owner}"
TENANT_NAME="${PLATFORM_TENANT_NAME:-farmerxential}"

# ---------------------------------------------------------------- safety rail
# This sets a password on an administrator account that can see and change every organisation on
# the platform. Against a local database that is a chore; against a real one it is an incident.
# Refuse anything that is not plainly local unless the caller says otherwise in as many words.
if [[ ! "$DB_URL" =~ @(localhost|127\.0\.0\.1|\[::1\]|host\.docker\.internal)[:/] ]]; then
  if [[ "${I_UNDERSTAND_THIS_IS_NOT_LOCAL:-}" != "yes" ]]; then
    cat >&2 <<EOF
Refusing to run: DATABASE_URL does not point at a local database.

  $DB_URL

This grants full platform administration. If you genuinely mean to do it against this database,
re-run with I_UNDERSTAND_THIS_IS_NOT_LOCAL=yes — and consider using the invite/activation flow
instead, which lets the person choose their own password and never puts it through a shell.
EOF
    exit 1
  fi
  echo "!! Proceeding against a NON-LOCAL database at your explicit instruction." >&2
fi

command -v psql >/dev/null || { echo "psql not found on PATH" >&2; exit 1; }
python3 -c 'import bcrypt' 2>/dev/null || {
  echo "The python3 'bcrypt' module is required: pip3 install bcrypt" >&2; exit 1;
}

# ---------------------------------------------------------------- gather input
if [[ -z "$EMAIL" ]]; then
  read -r -p "Platform owner email: " EMAIL
fi
[[ -n "$EMAIL" ]] || { echo "An email is required." >&2; exit 1; }

if [[ -z "${PLATFORM_OWNER_PASSWORD:-}" ]]; then
  read -r -s -p "Password: " PLATFORM_OWNER_PASSWORD; echo
  read -r -s -p "Confirm:  " CONFIRM; echo
  [[ "$PLATFORM_OWNER_PASSWORD" == "$CONFIRM" ]] || { echo "Passwords do not match." >&2; exit 1; }
fi
# Matches the backend's own minimum so a seeded account cannot be one the app would have rejected.
if (( ${#PLATFORM_OWNER_PASSWORD} < 8 )); then
  echo "Password must be at least 8 characters." >&2; exit 1
fi

# `phone` is NOT NULL and unique per tenant, so one has to exist. Derived rather than prompted when
# not given: it is not used to reach anybody here, it just has to be there and be unique.
if [[ -z "$PHONE" ]]; then
  PHONE="+00000000$(printf '%03d' $(( RANDOM % 1000 )))"
fi

# Cost 12, matching the hashes already in this database. Spring's BCryptPasswordEncoder verifies
# whatever cost is recorded in the hash itself, so this does not have to match its default of 10.
HASH="$(PW="$PLATFORM_OWNER_PASSWORD" python3 -c '
import bcrypt, os
print(bcrypt.hashpw(os.environ["PW"].encode(), bcrypt.gensalt(12)).decode())
')"

# ---------------------------------------------------------------- apply
# One transaction: a half-seeded owner — an account with no roles, or roles on no account — is worse
# than none, because it looks like it worked.
psql "$DB_URL" -v ON_ERROR_STOP=1 --quiet \
  -v email="$EMAIL" -v hash="$HASH" -v phone="$PHONE" \
  -v first="$FIRST" -v last="$LAST" -v tname="$TENANT_NAME" <<'SQL'
BEGIN;

-- The platform tenant. Created only if the estate genuinely has none; if one already exists it is
-- left exactly as it is, name included.
INSERT INTO tenants (name, slug, code, type, status)
SELECT :'tname', 'farmerxential', 'PLTFRM', 'PLATFORM', 'ACTIVE'
WHERE NOT EXISTS (SELECT 1 FROM tenants WHERE type = 'PLATFORM');

CREATE TEMP TABLE _seed ON COMMIT DROP AS
SELECT id AS tenant_id FROM tenants WHERE type = 'PLATFORM' ORDER BY created_at LIMIT 1;

-- The account. Conflict on (tenant_id, email) so re-running resets the password rather than
-- failing, which is the whole reason anyone runs this twice.
INSERT INTO users (tenant_id, first_name, last_name, email, phone, password_hash, status)
SELECT tenant_id, :'first', :'last', :'email', :'phone', :'hash', 'active' FROM _seed
ON CONFLICT (tenant_id, email) DO UPDATE
  SET password_hash = EXCLUDED.password_hash,
      status        = 'active',
      updated_at    = now();

-- OWNER and SUPER_ADMIN, both scoped to this tenant. Authz.PLATFORM_OWNERS accepts either; granting
-- both means the account still works if one is later narrowed.
INSERT INTO user_roles (user_id, role_id)
SELECT u.id, r.id
FROM _seed s
JOIN users u ON u.tenant_id = s.tenant_id AND u.email = :'email'
JOIN roles r ON r.tenant_id = s.tenant_id AND r.name IN ('OWNER', 'SUPER_ADMIN')
ON CONFLICT (user_id, role_id) DO NOTHING;

COMMIT;
SQL

# ---------------------------------------------------------------- confirm
echo
psql "$DB_URL" --quiet -v email="$EMAIL" <<'SQL'
\pset border 2
SELECT u.email,
       t.name AS tenant,
       t.type,
       u.status,
       string_agg(r.name, ', ' ORDER BY r.name) AS roles
FROM users u
JOIN tenants t    ON t.id = u.tenant_id
LEFT JOIN user_roles ur ON ur.user_id = u.id
LEFT JOIN roles r ON r.id = ur.role_id
WHERE u.email = :'email' AND t.type = 'PLATFORM'
GROUP BY u.email, t.name, t.type, u.status;
SQL

echo
echo "Done. Sign in with that email and the password you just set; you should land on /platform."
