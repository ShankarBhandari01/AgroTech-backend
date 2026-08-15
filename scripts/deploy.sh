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

TOKEN=$(curl -sf -H "Metadata-Flavor: Google" \
  "http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/token" \
  | python3 -c 'import sys,json; print(json.load(sys.stdin)["access_token"])')

echo "$TOKEN" | sudo docker login -u oauth2accesstoken --password-stdin "https://$REGISTRY"

sudo APP_IMAGE="$IMAGE" docker compose -f docker-compose.prod.yml pull
sudo APP_IMAGE="$IMAGE" docker compose -f docker-compose.prod.yml up -d --remove-orphans
sudo docker image prune -f

# Actuator lives under spring.webflux.base-path, not at the root — /actuator/health is a 404.
# 40 x 5s: a cold JVM start on a shared-vCPU e2-medium takes over a minute to serve traffic.
for i in $(seq 1 40); do
  if sudo docker exec agri-app wget -qO- http://localhost:8080/api/v1/actuator/health 2>/dev/null | grep -q '"status":"UP"'; then
    echo "app healthy after $((i * 5))s"
    exit 0
  fi
  sleep 5
done

echo "app did not become healthy" >&2
sudo docker compose -f docker-compose.prod.yml logs --tail=60 app >&2
exit 1
