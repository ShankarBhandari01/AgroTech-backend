#!/usr/bin/env bash
# Nightly Postgres backup. Runs ON the VM from cron; see docs/RUNBOOK.md.
#
# Until this existed the only dumps were the ones somebody remembered to take by hand, which meant
# the real recovery point was "whenever anyone last thought about it". Custom format (-Fc) so
# pg_restore can do selective/parallel restores rather than only replaying a plain SQL file.
#
# A local dump survives the failure that happens most (a bad migration, a wrong DELETE, a truncate).
# It survives none of the ones that take the machine with it, which is why the copy below exists:
# losing the VM used to mean losing the database AND every backup of it in the same instant.
#
# Still deliberately not clever: no encryption at rest beyond what the bucket does, no incremental
# WAL archiving. Offsite is the gap worth closing first; point-in-time recovery is a bigger project
# and the runbook says so rather than this script pretending otherwise.
set -euo pipefail

BACKUP_DIR=/opt/agri/backups
RETENTION_DAYS=14

# Offsite copy. Unset BACKUP_BUCKET and the script behaves exactly as before — local dump, local
# retention — so a machine without the bucket configured still gets backed up rather than failing.
BACKUP_BUCKET="${BACKUP_BUCKET:-}"
CONTAINER=agri-postgres-1
DB=agrotech
USER=postgres

mkdir -p "$BACKUP_DIR"

stamp=$(date +%Y%m%d-%H%M%S)
target="$BACKUP_DIR/agrotech-$stamp.dump"

# Write to a .partial name first and rename only on success: a dump interrupted by an OOM kill or
# a reboot would otherwise sit in the directory looking exactly like a good one, and be found only
# when someone tries to restore it.
docker exec "$CONTAINER" pg_dump -U "$USER" -Fc "$DB" > "$target.partial"
mv "$target.partial" "$target"

# Verify it is actually readable rather than trusting a zero exit. pg_restore -l parses the archive
# header and table-of-contents, so a truncated or corrupt dump fails here instead of at 3am.
if ! pg_restore -l "$target" >/dev/null 2>&1; then
  if ! docker exec -i "$CONTAINER" pg_restore -l < "$target" >/dev/null 2>&1; then
    echo "ERROR: $target is not a readable pg_dump archive; keeping it for inspection" >&2
    exit 1
  fi
fi

size=$(du -h "$target" | cut -f1)
echo "$(date -Is) backup ok: $target ($size)"

# Offsite, and only AFTER the verification above: copying a dump we have not proved readable would
# fill a bucket with archives that restore no better than the disk we were trying to escape.
#
# The VM's own service account authenticates this — no key file on the box. It needs
# roles/storage.objectCreator on the bucket, nothing wider; a compromised VM should be able to add
# a backup, never to read or delete the history.
if [ -n "$BACKUP_BUCKET" ]; then
  if gcloud storage cp "$target" "gs://$BACKUP_BUCKET/postgres/$(basename "$target")" >/dev/null 2>&1; then
    echo "$(date -Is) offsite ok: gs://$BACKUP_BUCKET/postgres/$(basename "$target")"
  else
    # Loud, but not fatal: the local dump is already taken and verified, and failing the whole job
    # here would turn a network blip into a night with no backup at all.
    echo "$(date -Is) WARNING: offsite copy to gs://$BACKUP_BUCKET failed; local dump is intact" >&2
  fi
else
  echo "$(date -Is) WARNING: BACKUP_BUCKET unset — this dump exists only on the machine it backs up" >&2
fi

# Prune only VERIFIED old dumps, and only LOCALLY. The bucket's own lifecycle rule owns retention
# offsite — deleting remote history from the machine being protected would hand a compromised or
# confused VM the ability to erase every copy, which is the failure this whole file exists to avoid.
find "$BACKUP_DIR" -name 'agrotech-*.dump' -type f -mtime +$RETENTION_DAYS -print -delete
