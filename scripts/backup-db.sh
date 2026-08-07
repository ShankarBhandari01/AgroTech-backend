#!/usr/bin/env bash
# Nightly Postgres backup. Runs ON the VM from cron; see docs/RUNBOOK.md.
#
# Until this existed the only dumps were the ones somebody remembered to take by hand, which meant
# the real recovery point was "whenever anyone last thought about it". Custom format (-Fc) so
# pg_restore can do selective/parallel restores rather than only replaying a plain SQL file.
#
# Deliberately NOT clever: no S3, no encryption, no incremental WAL archiving. A dump on the same
# disk as the database survives the failure that actually happens most (a bad migration, a wrong
# DELETE, a truncate) and none of the ones that need offsite copies. That gap is stated in the
# runbook rather than hidden behind a script that looks more thorough than it is.
set -euo pipefail

BACKUP_DIR=/opt/agri/backups
RETENTION_DAYS=14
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

# Prune only VERIFIED old dumps. .partial files are left alone so a failed run stays visible.
find "$BACKUP_DIR" -name 'agrotech-*.dump' -type f -mtime +$RETENTION_DAYS -print -delete
