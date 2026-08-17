# Operations Runbook

Everything needed to deploy, roll back, read logs, reach the database, and diagnose the
failures we have actually hit. Assumes no prior contact with this system.

Config reference (env vars, profiles, migrations) lives in [DEPLOYMENT.md](./DEPLOYMENT.md);
this document is operations only.

## At a glance

| Thing | Value |
|---|---|
| Public URL | https://34-142-56-214.sslip.io |
| API base path | `/api/v1` (WebFlux `spring.webflux.base-path` — `/actuator/health` at the root is a **404**) |
| GCP project | `farmerxential-backend` (number `264151658905`) |
| Region / zone | `europe-west2` / `europe-west2-a` |
| VM | `lalishank`, e2-medium, external IP `34.142.56.214` |
| Compose dir on VM | `/opt/agri` (`docker-compose.prod.yml`, `nginx/`, `.env`, `backups/`) |
| Containers | `agri-app`, `agri-ml`, `agri-postgres-1`, `agri-redis-1`, `agri-nginx-1` |
| Image registry | `europe-west2-docker.pkg.dev/farmerxential-backend/agri/backend:<commit-sha>` |
| Secrets | `/opt/agri/.env` only. Root-owned, never in git, never in CI. |
| Deploy trigger | push to `master` |

### Prerequisites on your laptop

```bash
gcloud auth login
gcloud config set project farmerxential-backend
gcloud compute instances list          # should show lalishank RUNNING
```

Every `gcloud compute ssh` below logs you in through OS Login as
`iamshankarbhandari_gmail_com` (CI logs in as `sa_<id>`). No principal is in the `docker`
group, but OS Login admins get passwordless `sudo` — **every docker command on the VM needs
`sudo`**.

---

## First 5 minutes of an incident

Run these in order. Stop when one of them explains the symptom.

```bash
# 1. Is it up? Expect {"status":"UP"}
curl -sS https://34-142-56-214.sslip.io/api/v1/actuator/health

# 2. What is actually deployed? Compare build.commit with origin/master.
curl -sS https://34-142-56-214.sslip.io/api/v1/actuator/info
git rev-parse origin/master

# 3. What do the app logs say?
gcloud compute ssh lalishank --zone europe-west2-a \
  --command "sudo docker logs --tail 200 agri-app"

# 4. Are all five containers Up (and healthy)?
gcloud compute ssh lalishank --zone europe-west2-a --command "sudo docker ps -a"

# 5. Is the VM out of memory or disk?
gcloud compute ssh lalishank --zone europe-west2-a \
  --command "free -m; df -h /; sudo docker stats --no-stream"
```

Interpretation:

| Observation | Go to |
|---|---|
| 502 from nginx, deploy finished < 2 min ago | [Failure 5](#5-nginx-returns-502-right-after-a-deploy) — probably not a fault |
| `build.commit` ≠ `origin/master` | The last deploy failed or never ran. Check the Actions tab, then [Deploy](#deploy) |
| A container is `Exited` / `Restarting` | `sudo docker logs --tail 200 <name>`, then [Common failures](#common-failures) |
| `agri-ml` gone, `free -m` near zero, `dmesg` shows oom-kill | [VM resources](#vm-resources-and-memory) |
| Health UP but endpoints 500 | [Failure 1](#1-500-on-admin-dashboardsessions-and-online) and the app logs |

---

## Routine operations

All VM commands can be run in one shot from your laptop with
`gcloud compute ssh lalishank --zone europe-west2-a --command "<cmd>"`, or interactively by
dropping the `--command` and running the right-hand side there.

| Task | Command |
|---|---|
| SSH to the VM | `gcloud compute ssh lalishank --zone europe-west2-a` |
| Health | `curl -sS https://34-142-56-214.sslip.io/api/v1/actuator/health` |
| Running build | `curl -sS https://34-142-56-214.sslip.io/api/v1/actuator/info` |
| Container status | `sudo docker ps -a` |
| Tail app logs | `sudo docker logs -f --tail 100 agri-app` |
| Restart just the app | `sudo docker restart agri-app` |
| Restart the whole stack | `sudo APP_IMAGE=$(sudo docker inspect -f '{{.Config.Image}}' agri-app) docker compose -f /opt/agri/docker-compose.prod.yml up -d` |
| Reload nginx config | `sudo docker restart agri-nginx-1` |
| Read a secret | `sudo grep -o '^JWT_SECRET=.*' /opt/agri/.env` |
| Edit secrets | `sudo nano /opt/agri/.env` then restart the affected containers |
| psql on the VM | `sudo docker exec -it agri-postgres-1 psql -U postgres -d agrotech` |
| redis-cli on the VM | `sudo docker exec -it agri-redis-1 redis-cli` |
| Disk / memory | `df -h /; free -m; sudo docker stats --no-stream` |
| Reclaim disk | `sudo docker image prune -af && sudo docker builder prune -af` |
| List deployable tags | `gcloud artifacts docker tags list europe-west2-docker.pkg.dev/farmerxential-backend/agri/backend --format='value(tag)' \| tail -20` |

> **Never run bare `sudo docker compose -f docker-compose.prod.yml up -d`.** `APP_IMAGE` and
> `ML_IMAGE` come from the environment/`.env`; with `APP_IMAGE` unset compose resolves the app
> image to an empty string and the app service breaks. Use `~/deploy.sh` or set `APP_IMAGE`
> explicitly, as in the table above.

---

## Deploy

**Push to `master`.** That is the whole procedure. `.github/workflows/deploy.yml` then:

1. verifies the five repo Variables are set,
2. `gradle test`,
3. `docker build --build-arg GIT_SHA=<sha>`,
4. authenticates to GCP with Workload Identity Federation (no service-account JSON anywhere),
5. pushes `…/agri/backend:<sha>` to Artifact Registry,
6. `scp --recurse`s `docker-compose.prod.yml`, `nginx/`, `scripts/deploy.sh` to the VM home dir,
7. runs `~/deploy.sh '<image>' 'europe-west2-docker.pkg.dev'`,
8. records the result in the repo's **Deployments** tab.

`scripts/deploy.sh` installs the compose files into `/opt/agri` as root, logs docker into the
registry using the VM's own metadata token, pulls, `up -d --remove-orphans`, prunes old images,
then polls `http://localhost:8080/api/v1/actuator/health` inside `agri-app` **40 × 5s = 200s**.
If the app never reports `UP` it dumps the last 60 log lines and exits non-zero, failing the job.

Pushes to `development` and PRs into `master` run tests/build only and can never reach the VM.

Verify after a deploy:

```bash
curl -sS https://34-142-56-214.sslip.io/api/v1/actuator/info   # build.commit == the SHA you pushed
```

### Manual / emergency deploy (CI unavailable)

Builds in Cloud Build so nothing depends on your laptop's Docker.

```bash
TAG=$(git rev-parse --short HEAD)
REPO=europe-west2-docker.pkg.dev/farmerxential-backend/agri/backend

gcloud builds submit --tag "$REPO:$TAG" --region=europe-west2 .

gcloud compute scp --recurse scripts/deploy.sh docker-compose.prod.yml nginx \
  lalishank:~ --zone europe-west2-a

gcloud compute ssh lalishank --zone europe-west2-a \
  --command "chmod +x ~/deploy.sh && ~/deploy.sh '$REPO:$TAG' 'europe-west2-docker.pkg.dev'"
```

Note: `gcloud builds submit` does not pass `--build-arg GIT_SHA`, so `/actuator/info` will
report `commit: unknown` for a manually built image. That is expected; note the tag you used.

---

## Rollback

Preferred path — no rebuild, byte-identical to what was running before:

1. **Actions → deploy → Run workflow**
2. Set **`image_tag`** to a previous tag (a commit SHA; see the Deployments tab or the tag list
   command in [Routine operations](#routine-operations)).
3. Run. Test and build are skipped. The tag is validated against Artifact Registry **before the
   VM is touched** — a typo fails the job instead of stopping the running container.

Takes about a minute.

If GitHub itself is down, do it on the VM:

```bash
gcloud compute ssh lalishank --zone europe-west2-a
sudo ~/deploy.sh \
  'europe-west2-docker.pkg.dev/farmerxential-backend/agri/backend:<old-sha>' \
  'europe-west2-docker.pkg.dev'
```

Rollback rolls back **code only**. Flyway migrations are not reversed — see
[Known gaps](#known-gaps).

---

## Logs

### Directly on the VM (fastest, use this during an incident)

```bash
gcloud compute ssh lalishank --zone europe-west2-a \
  --command "sudo docker logs -f --tail 100 agri-app"
```

Swap `agri-app` for `agri-ml`, `agri-postgres-1`, `agri-redis-1`, `agri-nginx-1`.
Useful variants:

```bash
sudo docker logs --since 30m agri-app
sudo docker logs --tail 500 agri-app 2>&1 | grep -i 'exception\|error'
```

### Google Cloud Logging (history, search, post-mortems)

The Ops Agent runs a `files` receiver tailing `/var/lib/docker/containers/*/*-json.log`, so
container stdout/stderr lands in Logs Explorer.

```
logName:"docker_containers"
```

Narrow with the log line content, e.g.:

```
logName:"docker_containers" AND jsonPayload.log:"AccessDeniedException"
```

Or from the CLI:

```bash
gcloud logging read 'logName:"docker_containers" AND jsonPayload.log:"Exception"' \
  --limit 50 --freshness 1h --format='value(timestamp, jsonPayload.log)'
```

> **Volume warning.** The app logs full request **and** response bodies. Cloud Logging's free
> tier is 50 GiB/month and a busy day can eat into it fast. If ingestion cost becomes an issue,
> add an exclusion filter in Logs Router or turn the body logging down — do not silently let it
> run into billing.

---

## Database access

Postgres publishes on the VM's **loopback only** (`127.0.0.1:5432` in
`docker-compose.prod.yml`). Docker inserts its own iptables rules ahead of the VPC firewall, so
binding to `0.0.0.0` would expose it to the internet regardless of GCP firewall rules. **Never
open 5432 in the firewall.** The only route in is an SSH tunnel.

### Tunnel from your laptop

```bash
# leave this running in its own terminal
gcloud compute ssh lalishank --zone europe-west2-a -- -N -L 5433:localhost:5432
```

Then connect to:

| Field | Value |
|---|---|
| Host / port | `localhost` / `5433` |
| Database | `agrotech` |
| User | `postgres` |
| Password | `sudo grep -o '^DB_PASSWORD=.*' /opt/agri/.env` (run on the VM) |

```bash
psql -h localhost -p 5433 -U postgres -d agrotech
```

### pgAdmin

pgAdmin can manage its own tunnel instead — use a "SSH Tunnel" connection:

| Field | Value |
|---|---|
| Tunnel host / port | `34.142.56.214` : `22` |
| Tunnel username | `iamshankarbhandari_gmail_com` |
| Identity file | `~/.ssh/google_compute_engine` |
| DB host / port (through tunnel) | `localhost` : `5432` |

### Straight to psql inside the container

No tunnel needed if you are already on the VM:

```bash
sudo docker exec -it agri-postgres-1 psql -U postgres -d agrotech
```

Useful one-liners:

```sql
SELECT * FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 5;
SELECT pid, state, query_start, left(query, 80) FROM pg_stat_activity WHERE state <> 'idle';
SELECT pg_size_pretty(pg_database_size('agrotech'));
```

---

## Backups

**pg_dump is not automated.** Nothing takes a scheduled backup today — see
[Known gaps](#known-gaps). Take one manually before any risky change (migration, restore,
data fix):

```bash
gcloud compute ssh lalishank --zone europe-west2-a --command \
  "sudo sh -c 'docker exec agri-postgres-1 pg_dump -U postgres -Fc agrotech > /opt/agri/backups/agrotech-\$(date +%Y%m%d-%H%M%S).dump'"

# list what exists
gcloud compute ssh lalishank --zone europe-west2-a --command "sudo ls -lh /opt/agri/backups"
```

Restore (destructive — stop the app first so it cannot write mid-restore):

```bash
gcloud compute ssh lalishank --zone europe-west2-a
sudo docker stop agri-app
sudo docker cp /opt/agri/backups/agrotech-<timestamp>.dump agri-postgres-1:/tmp/restore.dump
sudo docker exec agri-postgres-1 pg_restore -U postgres -d agrotech --clean --if-exists /tmp/restore.dump
sudo docker start agri-app
```

Copy a dump to your laptop:

```bash
gcloud compute scp lalishank:/opt/agri/backups/<file>.dump . --zone europe-west2-a
```

(The dumps are root-owned; `sudo cp` them to your home dir on the VM first if scp is denied.)

---

## Redis

```bash
sudo docker exec -it agri-redis-1 redis-cli
```

| Key | Meaning |
|---|---|
| `user_session:{sessionId}` | The session blob — source of truth for a device session |
| `refresh_token:{sessionId}` | Current refresh token (`…:previous` holds the rotated one) |
| `user_sessions_set:{userId}` | Set of that user's session ids |
| `online:{tenantId}:{userId}` | Presence. 90s TTL, refreshed by a 30s WebSocket heartbeat |
| `rate-limit:{auth\|tile\|req}:{key}` | Redisson `RRateLimiter` buckets, keyed by user id or IP |

```bash
# who is online for a tenant
redis-cli --scan --pattern 'online:<tenantId>:*'

# force-logout one user (drops sessions; they must log in again)
redis-cli --scan --pattern 'user_session:*'

# clear a rate-limit bucket that is wrongly blocking someone
redis-cli --scan --pattern 'rate-limit:auth:*' | xargs -r redis-cli del
```

Flushing Redis logs everyone out and drops queued ML jobs. It does not lose durable data — all
of it is cache/session state — but treat it as user-visible.

---

## Common failures

### 1. 500 on `/admin-dashboard/sessions` and `/online`

**Symptom** — HTTP 500; logs contain
`IllegalStateException: Sync methods can't be invoked from async/rx/reactive listeners`.

**Cause** — Redisson refuses its blocking API when called from its own `redisson-netty-*`
event-loop threads. `RateLimitingWebFilter` subscribes the downstream request inside a Redisson
*reactive* `flatMap`, so controller code ends up executing on those threads, and any blocking
Redisson call there throws.

**Fix** — already fixed: `DeviceSessionService` wraps blocking Redisson work in
`withContext(Dispatchers.IO)` (`onRedisThread`, `DeviceSessionService.kt:137`). If this
reappears, a new blocking Redisson call was added outside that wrapper. Grep for
`redissonClient.` in request-path code and move it onto `Dispatchers.IO`.

### 2. Uploads fail with 500

**Symptom** — `AccessDeniedException: /data/uploads/staging` on any file upload.

**Cause** — the `uploads` named volume's mount point was created `root:root`, but the app runs
as the non-root `agri` user (uid 100, gid 101). Docker only propagates ownership into a volume
from a directory that already exists in the image; on volumes created before the Dockerfile did
that, the mount point stays root-owned.

**Fix** (persists in the volume, survives redeploys):

```bash
gcloud compute ssh lalishank --zone europe-west2-a \
  --command "sudo docker exec -u 0 agri-app chown -R 100:101 /data/uploads"
```

Fresh volumes no longer need this — the Dockerfile creates and chowns `/data/uploads`.

### 3. ML predictions return 400

**Symptom** — prediction endpoints 400; `agri-ml` logs show
`ModuleNotFoundError: No module named '_loss'` from inside `joblib.load`.

**Cause** — scikit-learn version skew: the `.pkl` models were trained with a different version
than the one in the ML image. joblib unpickles against internal sklearn modules that moved.

**Fix** — pin `scikit-learn`, `numpy` and `joblib` in the ML service image to the versions the
models were trained with, rebuild, and update `ML_IMAGE` in `/opt/agri/.env`, then:

```bash
sudo docker compose -f /opt/agri/docker-compose.prod.yml up -d ml
sudo docker logs --tail 50 agri-ml
```

The Kotlin app degrades to `{"available": false}` when ML is unreachable and `ml` is
deliberately *not* in the app's `depends_on`, so this never takes the API down — only
predictions.

### 4. Every CI workflow fails with `startup_failure` in 0s and no logs

**Symptom** — runs go red instantly, no job logs at all, across every workflow.

**Cause (a)** — the repo's Actions policy is `allowed_actions: local_only`, which blocks every
third-party action (`actions/checkout` included) before a runner is ever assigned.

**Cause (b)** — the five repo **Variables** are unset. `GCP_PROJECT_NUMBER` empty produces a
malformed `workload_identity_provider` path that fails at Google's STS edge with an opaque error
and **no entry in the project audit log**. (`deploy.yml` now fails fast with a clear message on
this, but older refs will not.)

**Check both:**

```bash
gh api repos/OWNER/REPO/actions/permissions
gh variable list
```

**Fix:**

```bash
gh api repos/OWNER/REPO/actions/permissions -X PUT \
  -F enabled=true -f allowed_actions=all

gh variable set GCP_PROJECT_ID     --body farmerxential-backend
gh variable set GCP_PROJECT_NUMBER --body 264151658905
gh variable set GCP_REGION         --body europe-west2
gh variable set GCE_INSTANCE       --body lalishank
gh variable set GCE_ZONE           --body europe-west2-a
```

These are **Variables**, not Secrets (Settings → Secrets and variables → Actions → Variables).

### 5b. nginx will not start if the app container is missing

**Symptom** — `agri-nginx-1` restart-loops; logs show
`host not found in upstream "app:8080"`.

**Cause** — a difference from Caddy, not a fault in the config. nginx resolves upstream hostnames
once at startup and refuses to start if they do not resolve; Caddy resolved lazily per request, so
it stayed up and returned 502. `depends_on: app` means the app *container* exists before nginx
starts, so a slow JVM boot is fine — this only bites when the app container fails to be created at
all (bad image tag, failed pull).

**Fix** — fix the app container; nginx recovers on its own via `restart: always`. Check
`sudo docker compose -f /opt/agri/docker-compose.prod.yml ps` first: if `app` is absent rather than
unhealthy, nginx is a symptom, not the cause.

---

### 5. nginx returns 502 right after a deploy

**Symptom** — 502 Bad Gateway for the first 50–90 seconds after a deploy.

**Cause** — not a fault. The JVM cold-starts slowly on a shared-vCPU e2-medium; nginx is already
up and proxying to an app that is not listening yet.

**Fix** — wait. `deploy.sh` polls health for up to 200s and only fails the job if the app is
still not `UP`. If it is still 502 after ~3 minutes, the app failed to start:

```bash
sudo docker logs --tail 200 agri-app
```

Most common real causes: missing `JWT_SECRET` (the app refuses to start outside `dev` without a
real one), unreachable Postgres, or a failed Flyway migration.

---

## VM resources and memory

`lalishank` is an **e2-medium: 2 shared vCPU, ~3.9 GB RAM**, shared by the JVM, Postgres, Redis,
nginx and the ML service (which loads torch). **Memory is tight.** The JVM is capped by
`-XX:MaxRAMPercentage=75.0` with `-XX:+ExitOnOutOfMemoryError`, so an app OOM kills the
container and `restart: always` brings it back — expect a health blip, not a silent hang.

```bash
free -m
sudo docker stats --no-stream
sudo dmesg -T | grep -i 'killed process'     # confirm an OOM kill
```

If `agri-ml` is being OOM-killed (it is the biggest and the most expendable), the fix is more
RAM, not tuning:

```bash
gcloud compute instances stop lalishank --zone europe-west2-a
gcloud compute instances set-machine-type lalishank --zone europe-west2-a \
  --machine-type e2-standard-2                       # 2 vCPU / 8 GB
gcloud compute instances start lalishank --zone europe-west2-a
```

This is a **full outage** for the duration (a few minutes) and the external IP must be static or
it will change — verify with `gcloud compute addresses list` before stopping. `restart: always`
brings every container back on boot; confirm with `sudo docker ps` and the health endpoint.

Stop-gap if you cannot resize right now: `sudo docker stop agri-ml`. Predictions return
`available: false`; everything else keeps working.

---

## Firewall and network

Only two ingress paths exist:

| Rule | Ports | Source | Target |
|---|---|---|---|
| `allow-web` | tcp:80, tcp:443 | `0.0.0.0/0` | tag `http-server` |
| default SSH | tcp:22 | GCP default | all |

```bash
gcloud compute firewall-rules list
```

**Do not add rules for Postgres (5432), Redis (6379) or the ML service (8000).** They are
reachable only over the compose network (and Postgres additionally over VM loopback) by design.
Anything that needs them uses an SSH tunnel.

nginx serves `$DOMAIN` from `/opt/agri/.env`, defaulting to `_` (any host) on `:80`.
`COOKIE_SECURE` must be `true` whenever TLS is live and `false` only during a plain-HTTP bring-up
(Secure cookies are never sent over HTTP, and login fails silently without any error in the logs).

**TLS is manual.** Caddy used to obtain and renew Let's Encrypt certificates by itself; nginx does
not. To turn TLS on:

1. Point an A record at the VM and set `DOMAIN` in `/opt/agri/.env`.
2. Issue a certificate with the webroot already wired up in the config:
   `sudo docker run --rm -v /opt/agri/letsencrypt:/etc/letsencrypt -v /opt/agri/certbot_www:/var/www/certbot certbot/certbot certonly --webroot -w /var/www/certbot -d "$DOMAIN"`
3. Uncomment the `listen 443 ssl` block in `nginx/default.conf.template`.
4. `sudo docker restart agri-nginx-1`, then set `COOKIE_SECURE=true` and restart `agri-app`.

Renewal is also manual — put step 2 plus the restart on a cron, or the certificate expires in 90
days and the site goes down.

---

## Known gaps

Stated plainly so nobody discovers them at 3am:

- **No automated backups.** `pg_dump` is manual (see [Backups](#backups)). There is no schedule,
  no retention policy, no off-VM copy — the dumps in `/opt/agri/backups` sit on the same disk as
  the database they protect. A disk loss loses both. Highest-value fix available.
- **Single VM = single point of failure.** One `e2-medium` runs the app, database, cache, ML
  service and reverse proxy. No redundancy, no failover; every deploy and every reboot is a brief
  outage. There is no load balancer in front of it.
- **No staging environment.** `master` deploys straight to production. The only pre-prod signal
  is `gradle test` plus a Docker build on PRs.
- **Migrations are not rolled back by a rollback.** Re-deploying an older image reverts code
  only; Flyway migrations already applied stay applied. Any migration must be backward-compatible
  with the previous image (expand/contract), or rollback breaks.
- **No alerting.** Nothing pages anyone. Failures are discovered by a user or by looking. There
  is no uptime check on `/api/v1/actuator/health` and no log-based alert.
- **Logging cost is unbounded.** Full request and response bodies go to Cloud Logging against a
  50 GiB/month free tier, with no exclusion filter.
- **Secrets live in one plaintext file** (`/opt/agri/.env`) on one VM, not in Secret Manager, and
  are not backed up anywhere. Losing the VM disk loses `JWT_SECRET` (invalidating every issued
  token) along with everything else.
- **Metrics are exposed but not scraped.** `/api/v1/actuator/prometheus` is served; nothing
  collects it.
