#!/bin/bash
# deploy.sh runs in the demo directory on the server (DEMO_DEPLOYMENT §3): pulls the release in .env.release, dumps
# the database, restores the newest pre-deploy dump within TARGET_SCHEMA when the release ends below the applied
# schema (only with RESTORE_DATABASE=true), starts every service and checks that app, frontend and ocr run the
# images of the release. No docker call reads stdin, so nothing consumes the caller's input.
set -euo pipefail

: "${TARGET_SCHEMA:?}"
RESTORE_DATABASE="${RESTORE_DATABASE:-false}"

compose() {
  docker compose -f docker-compose.yaml -f docker-compose.prod.yml --env-file .env.prod --env-file .env.release \
    "$@" < /dev/null
}

pre() {
  compose run --rm -T --no-deps backup predeploy.sh "$@"
}

release_image() {
  sed -n "s/^$1=//p" .env.release
}

number() {
  echo "$2" | grep -Eqx '[0-9]+' || { echo "$1 is not a migration number: '$2'"; exit 1; }
}

number TARGET_SCHEMA "$TARGET_SCHEMA"
compose pull --quiet --ignore-buildable
compose pull --quiet app frontend ocr
compose build --quiet backup
compose up -d --wait --wait-timeout 120 postgres
applied=$(pre schema)
number "the applied schema" "$applied"
pre dump
if [ "$applied" -gt "$TARGET_SCHEMA" ]; then
  dump=$(pre pick "$TARGET_SCHEMA") || {
    echo "the database is at V$applied, the release ends at V$TARGET_SCHEMA and no pre-deploy dump"
    echo "is that old: restore a nightly backup (DEMO_DEPLOYMENT §4) and run again"
    exit 1
  }
  if [ "$RESTORE_DATABASE" != true ]; then
    echo "the database is at V$applied, the release ends at V$TARGET_SCHEMA: run again with"
    echo "restore_database to restore $dump (every change after it is lost)"
    exit 1
  fi
  compose stop app backup
  pre restore "$dump"
fi
compose up -d --wait --wait-timeout 300 --remove-orphans

wrong=""
for pair in app:BACKEND_IMAGE frontend:FRONTEND_IMAGE ocr:OCR_IMAGE; do
  service=${pair%%:*}
  expected=$(release_image "${pair#*:}")
  id=$(compose ps -q "$service")
  running="no container"
  [ -z "$id" ] || running=$(docker inspect --format '{{.Config.Image}}' "$id" < /dev/null)
  [ "$running" = "$expected" ] || wrong="$wrong $service runs '$running', expected '$expected';"
done
[ -z "$wrong" ] || { echo "not on the release:$wrong"; exit 1; }
echo "deployed: $(release_image BACKEND_IMAGE), schema V$applied before the deploy"
