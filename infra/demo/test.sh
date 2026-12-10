#!/bin/bash
# Script test of deploy.sh (9.2.28) with a stub docker first on PATH whose every call reads stdin: every step runs,
# the schema numbers are checked, the rollback guard and restore, and the image check. Needs no containers.
set -euo pipefail
# the deploy job exports RESTORE_DATABASE for the whole job; every case sets its own inputs and stub switches
unset TARGET_SCHEMA RESTORE_DATABASE STUB_NO_DUMP STUB_STOPPED STUB_APP_IMAGE
here=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
passed=0

ok() {
  passed=$((passed + 1))
  echo "ok   $1"
}

no() {
  echo "FAIL $1"
  exit 1
}

mkdir "$work/bin"
cat > "$work/bin/docker" <<'STUB'
#!/bin/bash
cat >> "$STUB_LOG.stdin"
args="$*"
args=${args#compose -f docker-compose.yaml -f docker-compose.prod.yml --env-file .env.prod --env-file .env.release }
echo "$args" >> "$STUB_LOG"
image() {
  sed -n "s/^$1=//p" .env.release
}
case "$args" in
  *"predeploy.sh schema") echo "$STUB_APPLIED" ;;
  *"predeploy.sh pick"*) [ -z "${STUB_NO_DUMP:-}" ] || exit 1; echo "predeploy-20261210T120000-v${!#}.dump" ;;
  "ps -q "*) [ "${!#}" = "${STUB_STOPPED:-}" ] || echo "id-${!#}" ;;
  *" id-app") echo "${STUB_APP_IMAGE:-$(image BACKEND_IMAGE)}" ;;
  *" id-frontend") image FRONTEND_IMAGE ;;
  *" id-ocr") image OCR_IMAGE ;;
esac
STUB
chmod +x "$work/bin/docker"
cat > "$work/.env.release" <<'ENV'
BACKEND_IMAGE=ghcr.io/x/backend:main-f56b0fe
FRONTEND_IMAGE=ghcr.io/x/frontend:main-f56b0fe
OCR_IMAGE=ghcr.io/x/ocr:latest
ENV

# deploy [env assignments...] runs deploy.sh in the work directory with input on stdin; the calls are in $work/log
deploy() {
  rm -f "$work/log" "$work/log.stdin"
  (cd "$work" && printf 'echo swallowed\nexit 0\n' |
    env PATH="$work/bin:$PATH" STUB_LOG="$work/log" STUB_APPLIED=69 TARGET_SCHEMA=69 "$@" bash "$here/deploy.sh")
}

out=$(deploy 2>&1) || no "AC-1 deploy failed: $out"
grep -qx 'up -d --wait --wait-timeout 300 --remove-orphans' "$work/log" || no "AC-1 services not started: $out"
grep -qx 'run --rm -T --no-deps backup predeploy.sh dump' "$work/log" || no "AC-1 no pre-deploy dump"
[ ! -s "$work/log.stdin" ] || no "AC-1 a docker call read the caller's input: $(cat "$work/log.stdin")"
grep -q restore "$work/log" && no "AC-1 restore without a rollback"
echo "$out" | grep -qx 'deployed: ghcr.io/x/backend:main-f56b0fe, schema V69 before the deploy' ||
  no "AC-1 last line: $out"
ok "AC-1 every step runs and no docker call reads the caller's input"

rm -f "$work/log" "$work/log.stdin"
out=$(cd "$work" && env PATH="$work/bin:$PATH" STUB_LOG="$work/log" STUB_APPLIED=69 TARGET_SCHEMA=69 \
  bash -s < "$here/deploy.sh" 2>&1) || no "AC-1 deploy through bash -s failed: $out"
grep -qx 'up -d --wait --wait-timeout 300 --remove-orphans' "$work/log" || no "AC-1 bash -s stopped early: $out"
ok "AC-1 the script fed through bash -s also runs to the end"

out=$(deploy TARGET_SCHEMA=67 2>&1) && no "AC-1 rollback without restore_database accepted"
echo "$out" | grep -q "run again with" || no "AC-1 rollback message: $out"
grep -q 'up -d --wait --wait-timeout 300' "$work/log" && no "AC-1 started after a refused rollback"
out=$(deploy TARGET_SCHEMA=67 STUB_NO_DUMP=1 RESTORE_DATABASE=true 2>&1) && no "AC-1 rollback without a dump"
echo "$out" | grep -q "no pre-deploy dump" || no "AC-1 missing dump message: $out"
out=$(deploy TARGET_SCHEMA=67 RESTORE_DATABASE=true 2>&1) || no "AC-1 rollback failed: $out"
grep -qx 'run --rm -T --no-deps backup predeploy.sh restore predeploy-20261210T120000-v67.dump' "$work/log" ||
  no "AC-1 dump not restored"
[ "$(grep -nx 'stop app backup' "$work/log" | cut -d: -f1)" -lt "$(grep -n 'predeploy.sh restore' "$work/log" |
  cut -d: -f1)" ] || no "AC-1 restore before the app stopped"
ok "AC-1 a rollback needs restore_database and a dump that old, and restores it with the app stopped"

out=$(deploy STUB_APPLIED='WARNING: x' 2>&1) && no "AC-1 non-numeric applied schema accepted"
echo "$out" | grep -q "the applied schema is not a migration number" || no "AC-1 applied message: $out"
grep -q 'up -d --wait --wait-timeout 300' "$work/log" && no "AC-1 started with an unknown schema"
out=$(deploy TARGET_SCHEMA=v67 2>&1) && no "AC-1 non-numeric target schema accepted"
ok "AC-1 a schema that is not a number stops the deploy before anything starts"

out=$(deploy STUB_APP_IMAGE=ghcr.io/x/backend:main-7bb1581 2>&1) && no "AC-2 old backend image accepted"
echo "$out" | grep -q "app runs 'ghcr.io/x/backend:main-7bb1581', expected 'ghcr.io/x/backend:main-f56b0fe'" ||
  no "AC-2 image message: $out"
out=$(deploy STUB_STOPPED=ocr 2>&1) && no "AC-2 missing ocr container accepted"
echo "$out" | grep -q "ocr runs 'no container'" || no "AC-2 missing container message: $out"
ok "AC-2 a service on another image or without a container fails the deploy"

echo "deploy test: $passed passed"
