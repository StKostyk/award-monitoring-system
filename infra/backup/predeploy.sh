#!/bin/sh
# shellcheck shell=busybox
# predeploy.sh dump        dumps the database to predeploy-T-vN.dump on the state volume before a deploy (N: the
#                          highest applied migration), then prunes
# predeploy.sh prune       keeps the newest BACKUP_PREDEPLOY_KEEP and the newest of every schema, none older than
#                          BACKUP_KEEP_DAYS (also run by the nightly backup)
# predeploy.sh schema      prints the highest applied migration, 0 on an empty database
# predeploy.sh pick V      prints the name of the newest dump whose schema is at most V
# predeploy.sh restore F   replays the dump F in one transaction, with app stopped
set -eu
set -o pipefail
. /usr/local/bin/common.sh

STATE="${BACKUP_STATE_DIR:-/var/lib/backup}"
DUMPS="$STATE/predeploy"
KEEP="${BACKUP_PREDEPLOY_KEEP:-5}"

require PGHOST PGDATABASE PGUSER PGPASSWORD

schema() {
  if [ "$(psql -tAq -c "select to_regclass('flyway_schema_history') is not null")" = t ]; then
    psql -tAq -c "select coalesce(max(version::int), 0) from flyway_schema_history where success \
      and version is not null"
  else
    echo 0
  fi
}

lock() {
  mkdir -p "$STATE"
  exec 9> "$STATE/lock"
  timeout 900 flock 9 || fail "a backup has held the lock for 15 minutes"
}

prune() {
  [ -d "$DUMPS" ] || return 0
  rm -f "$DUMPS"/*.part
  ls -1 "$DUMPS" | sed -n 's/^predeploy-[0-9T]*-v\([0-9]*\)\.dump$/\1 &/p' | sort -k2 -r \
    | awk -v keep="$KEEP" '{ if (NR > keep && seen[$1]) print $2; seen[$1] = 1 }' | while read -r name; do
    rm -f "$DUMPS/$name" && echo "predeploy: removed $name"
  done
  [ "${BACKUP_KEEP_DAYS:-0}" -gt 0 ] || return 0
  cutoff=$(date -d "@$(( $(date +%s) - BACKUP_KEEP_DAYS * 86400 ))" +%Y%m%dT%H%M%S)
  ls -1 "$DUMPS" | while read -r name; do
    stamp=$(echo "$name" | sed -n 's/^predeploy-\([0-9]\{8\}T[0-9]\{6\}\)-v[0-9]*\.dump$/\1/p')
    if [ -n "$stamp" ] && [ "$stamp" \< "$cutoff" ]; then
      rm -f "$DUMPS/$name" && echo "predeploy: expired $name"
    fi
  done
}

dump() {
  lock
  mkdir -p "$DUMPS"
  chmod 700 "$DUMPS"
  name="predeploy-$(date +%Y%m%dT%H%M%S)-v$(schema).dump"
  pg_dump -Fc -f "$DUMPS/$name.part" || { rm -f "$DUMPS/$name.part"; fail "pre-deploy dump failed"; }
  mv "$DUMPS/$name.part" "$DUMPS/$name"
  echo "predeploy: $name written ($(wc -c < "$DUMPS/$name" | tr -d ' ') bytes)"
  prune
}

pick() {
  echo "$1" | grep -qx '[0-9]\{1,6\}' || fail "usage: predeploy.sh pick <migration version>"
  found=$(ls -1 "$DUMPS" 2>/dev/null | sed -n 's/^predeploy-[0-9T]*-v\([0-9]*\)\.dump$/\1 &/p' | sort -k2 -r \
    | awk -v max="$1" '!done && $1 <= max {print $2; done = 1}') || true
  [ -n "$found" ] || fail "no pre-deploy dump with schema v$1 or older"
  echo "$found"
}

restore() {
  echo "$1" | grep -qx 'predeploy-[0-9]\{8\}T[0-9]\{6\}-v[0-9]*\.dump' || fail "usage: predeploy.sh restore <dump>"
  [ -r "$DUMPS/$1" ] || fail "no dump $1"
  lock
  sessions=$(app_sessions)
  [ "$sessions" -eq 0 ] || fail "app is running ($sessions database sessions): stop it first"
  pg_restore -l "$DUMPS/$1" > /dev/null || fail "$1 is not a readable dump"
  echo "predeploy: pending erasure requests before the restore (repeat those missing below through psql):"
  pending
  pg_restore --no-owner -f - "$DUMPS/$1" | replay || fail "database restore failed; the database is unchanged"
  echo "predeploy: $1 restored (schema v$(schema), $(count users) users, $(count awards) awards)"
  echo "predeploy: pending erasure requests after the restore (due ones are carried out after app starts):"
  pending
}

pending() {
  psql -tAq -F ' ' -c "select r.user_id, u.email_address, r.scheduled_for from erasure_requests r \
    join users u using (user_id) where r.status = 'PENDING' order by r.scheduled_for" | sed 's/^/  /'
}

case "${1:-}" in
  dump) dump ;;
  prune) lock && prune ;;
  schema) schema ;;
  pick) pick "${2:-}" ;;
  restore) restore "${2:-}" ;;
  *) fail "usage: predeploy.sh dump | schema | pick <version> | restore <dump>" ;;
esac
