#!/usr/bin/env bash
# Runs ON the VM. Pulls the given image and restarts the compose stack.
#
# Everything uses sudo because OS Login creates a per-principal user (you SSH in as
# your-email_gmail_com, CI as sa_<id>) and none of them are in the docker group — but all
# OS Login admins get passwordless sudo. Registry auth goes through the VM's own metadata
# token rather than `gcloud auth configure-docker`, which would write to the calling user's
# ~/.docker/config.json while `sudo docker` reads root's.
#
# Usage: deploy.sh <full-image-ref> <registry-host>
set -euo pipefail

IMAGE="${1:?usage: deploy.sh <image> <registry-host>}"
REGISTRY="${2:?usage: deploy.sh <image> <registry-host>}"

# Files are scp'd next to this script in the SSH user's home, not straight into /opt/agri:
# OS Login users get sudo via sudoers.d, NOT via a group, so they cannot write to a directory
# they do not own no matter how its group is set. Move them into place as root instead.
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
sudo install -m 664 -o root -g root \
  "$SCRIPT_DIR/docker-compose.prod.yml" /opt/agri/
# nginx config is a directory (nginx.conf plus the envsubst template), so it needs its own target.
sudo install -d -m 755 -o root -g root /opt/agri/nginx
sudo install -m 664 -o root -g root \
  "$SCRIPT_DIR/nginx/nginx.conf" "$SCRIPT_DIR/nginx/default.conf.template" /opt/agri/nginx/

cd /opt/agri

# Preflight. Checked BEFORE anything is pulled or torn down, so a misconfigured VM costs a failed
# job rather than an outage.
#
# The failure this exists for: application.yml declares these as `${VAR:}` — an EMPTY default, not
# an absent one — so a key missing from .env does NOT stop the app booting. It starts, serves its
# own /health perfectly well, and only fails when it first reaches for the resource. On 2026-08-17
# a missing DB_APP_PASSWORD did exactly that: the deploy replaced the proxy, brought up two
# replicas that could not authenticate to Postgres, and by the time the health check failed the
# previous stack was already gone. Every login returned 500 until the key was added by hand.
#
# It lives here and not in CI because .env never leaves the VM — that is the whole point of the
# deployment model (see the workflow header).
#
# Deliberately only the keys with NO usable default. Anything application.yml or the compose file
# can supply is left out: a preflight that cries wolf gets commented out the first time it blocks
# a good deploy.
REQUIRED_ENV_KEYS=(DB_NAME DB_USER DB_PASSWORD DB_APP_PASSWORD JWT_SECRET ML_IMAGE)
missing=()
for key in "${REQUIRED_ENV_KEYS[@]}"; do
  # `=.+` so a present-but-empty key fails too — that is indistinguishable from absent to Spring.
  sudo grep -qE "^${key}=.+" /opt/agri/.env || missing+=("$key")
done
if (( ${#missing[@]} )); then
  echo "deploy aborted: /opt/agri/.env is missing (or has empty) ${#missing[@]} required key(s):" >&2
  printf '  - %s\n' "${missing[@]}" >&2
  echo "Add them to /opt/agri/.env on the VM, then re-run this deploy." >&2
  echo "Nothing was pulled, stopped or changed — the running stack is untouched." >&2
  exit 1
fi

# TLS renewal. Installed here, idempotently, so a rebuilt VM keeps it — Caddy renewed certificates
# on its own and nginx does not, which is the single thing most likely to take this site down
# unattended: the certificate simply expires ~90 days after issue and nothing warns the process.
#
# Twice daily is Let's Encrypt's own guidance; `renew` is a no-op until the cert is inside its
# 30-day window, so the cost is two exit-0 container starts a day.
#
# nginx is reloaded unconditionally rather than from --deploy-hook: the hook runs INSIDE the certbot
# container, which has no docker CLI and cannot reach the proxy. A graceful reload with no new cert
# costs nothing, and getting this wrong means a renewed certificate on disk that nginx never picks
# up — it holds the old one in memory until told otherwise, so the site expires anyway.
sudo tee /etc/cron.d/agri-certbot-renew >/dev/null <<'CRON'
# Managed by scripts/deploy.sh — edits here are overwritten on the next deploy.
SHELL=/bin/bash
PATH=/usr/local/sbin:/usr/local/bin:/sbin:/bin:/usr/sbin:/usr/bin
0 3,15 * * * root docker run --rm -v agri_letsencrypt:/etc/letsencrypt -v agri_certbot_www:/var/www/certbot certbot/certbot renew --webroot -w /var/www/certbot --quiet && docker exec agri-nginx-1 nginx -s reload
CRON
sudo chmod 644 /etc/cron.d/agri-certbot-renew

TOKEN=$(curl -sf -H "Metadata-Flavor: Google" \
  "http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/token" \
  | python3 -c 'import sys,json; print(json.load(sys.stdin)["access_token"])')

echo "$TOKEN" | sudo docker login -u oauth2accesstoken --password-stdin "https://$REGISTRY"

sudo APP_IMAGE="$IMAGE" docker compose -f docker-compose.prod.yml pull
sudo APP_IMAGE="$IMAGE" docker compose -f docker-compose.prod.yml up -d --remove-orphans
sudo docker image prune -f

# Actuator lives under spring.webflux.base-path, not at the root — /actuator/health is a 404.
# 40 x 5s: a cold JVM start on a shared-vCPU e2-medium takes over a minute to serve traffic.
#
# Through nginx rather than `docker exec agri-app`: the app now runs as two replicas, so there is
# no fixed container name to exec into, and this exercises the path a user actually takes —
# proxy, DNS resolution and all. Note it passes as soon as ONE replica answers; a second replica
# that never starts will not fail the deploy, which is the accepted limit of this check.
for i in $(seq 1 40); do
  # APP_IMAGE is passed like every other compose call here: the file interpolates it, and an unset
  # variable makes compose warn and resolve `image:` to empty.
  if sudo APP_IMAGE="$IMAGE" docker compose -f docker-compose.prod.yml exec -T nginx \
       wget -qO- http://app:8080/api/v1/actuator/health 2>/dev/null | grep -q '"status":"UP"'; then
    echo "app healthy after $((i * 5))s"
    exit 0
  fi
  sleep 5
done

echo "app did not become healthy" >&2
# APP_IMAGE is required even to read logs: the compose file interpolates it, and without it compose
# rejects the project with `service "app" has neither an image nor a build context specified` — so
# the one moment you need the application log, you get a parse error instead. That is exactly what
# happened on 2026-08-17, and it is why the cause had to be found by hand over SSH.
sudo APP_IMAGE="$IMAGE" docker compose -f docker-compose.prod.yml logs --tail=60 app >&2
# The health check goes through nginx, so a failure can also be the proxy rather than the app.
sudo APP_IMAGE="$IMAGE" docker compose -f docker-compose.prod.yml ps >&2
exit 1
