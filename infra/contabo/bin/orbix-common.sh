# shellcheck shell=bash disable=SC2034  # SC2034: constants are used by the scripts that source this file
# Shared helpers for the OrbixERP server toolkit. Installed to /usr/local/lib/orbix/common.sh and
# sourced by every orbix-* command. See docs/runbooks/contabo-deploy.md.
#
# Each instance runs as a Coolify service (project OrbixERP) with two containers, api and web,
# whose image version is the Coolify setting ORBIX_VERSION. The database is PostgreSQL on the host.
#
# Output of these commands is shown in GitHub Actions logs, and the repository is PUBLIC: print
# versions, timings and health only. Never print settings, passwords, application logs, Coolify
# API responses or data.

set -euo pipefail

ORBIX_ROOT=/opt/orbix
ORBIX_ETC=/etc/orbix
ORBIX_LOG_DIR=/var/log/orbix
ORBIX_DOMAIN_SUFFIX=orbixsystems.app
ORBIX_IMAGE_API=ghcr.io/godfreydesidery/orbixerp-api
ORBIX_IMAGE_WEB=ghcr.io/godfreydesidery/orbixerp-web
COOLIFY_API=http://127.0.0.1:8000/api/v1
COOLIFY_TOKEN_FILE=$ORBIX_ETC/coolify-api.token

die()  { echo "ERROR: $*" >&2; exit 1; }
info() { echo "==> $*"; }
warn() { echo "WARNING: $*" >&2; }

require_root() { [ "$(id -u)" -eq 0 ] || die "this command must run as root"; }

valid_instance_name() { [[ "${1:-}" =~ ^[a-z][a-z0-9-]{1,30}$ ]]; }

# Versions: 1.13.0 (normal) or main-<8 hex> (a hand-built image from a main commit).
valid_version() { [[ "${1:-}" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ || "${1:-}" =~ ^main-[0-9a-f]{8}$ ]]; }

# --- instance facts: /etc/orbix/<instance>.conf (no secrets; written by orbix-setup-instance) -----
conf_file() { printf '%s' "$ORBIX_ETC/$1.conf"; }

require_instance() {
  valid_instance_name "${1:-}" || die "invalid instance name"
  [ -f "$(conf_file "$1")" ] || die "instance '$1' is not set up on this server"
}

# conf_value <instance> <KEY>
conf_value() {
  local line
  line=$(grep -E "^$2=" "$(conf_file "$1")" | tail -n1 || true)
  printf '%s' "${line#*=}"
}

service_uuid() {
  local u
  u=$(conf_value "$1" COOLIFY_SERVICE_UUID)
  [[ "$u" =~ ^[a-z0-9]{20,40}$ ]] || die "COOLIFY_SERVICE_UUID missing in $(conf_file "$1")"
  printf '%s' "$u"
}

mgmt_port() {
  local p
  p=$(conf_value "$1" MGMT_PORT)
  [[ "$p" =~ ^[0-9]+$ ]] || die "MGMT_PORT missing in $(conf_file "$1")"
  printf '%s' "$p"
}

public_host() {
  local h
  h=$(conf_value "$1" PUBLIC_HOST)
  printf '%s' "${h:-erp-$1.$ORBIX_DOMAIN_SUFFIX}"
}

db_name() { printf 'erp_%s' "${1//-/_}"; }
db_role() { db_name "$1"; }   # one role per instance, named like its database (pg_hba "sameuser")

psql_db() { # psql_db <instance> <sql>: one value, as the postgres superuser (peer auth)
  sudo -u postgres psql -X -d "$(db_name "$1")" -tAc "$2"
}

db_reachable() { psql_db "$1" "select 1" >/dev/null 2>&1; }

db_table_count() {
  psql_db "$1" "select count(*) from pg_tables where schemaname='public'" 2>/dev/null || echo 0
}

# Migration state. "rank" changes whenever ANY migration row is added (versioned or repeatable),
# which is what decides whether going back to the previous version is safe.
schema_rank() {
  psql_db "$1" "select coalesce(max(installed_rank),0) from flyway_schema_history" 2>/dev/null || echo 0
}
schema_version() {
  local v
  v=$(psql_db "$1" "select coalesce(max(version::int),0) from flyway_schema_history where success and version ~ '^[0-9]+\$'" 2>/dev/null || echo "?")
  printf 'V%s' "$v"
}

# --- Coolify API (server-local; the token never leaves this server) ------------------------------
# coolify <METHOD> <PATH> [JSON]: response body on stdout; fails (without printing the body) on
# HTTP >= 400. Callers must not print the body publicly.
coolify() {
  local method=$1 path=$2 data=${3:-} out hdr code
  [ -r "$COOLIFY_TOKEN_FILE" ] || die "Coolify API token missing ($COOLIFY_TOKEN_FILE)"
  out=$(mktemp)
  # The token goes in through a root-only header file, never on the command line (ps shows those).
  hdr=$(mktemp)
  printf 'Authorization: Bearer %s\n' "$(cat "$COOLIFY_TOKEN_FILE")" > "$hdr"
  local args=(-sS -o "$out" -w '%{http_code}' -X "$method" -H "@$hdr")
  if [ -n "$data" ]; then args+=(-H "Content-Type: application/json" --data-binary @-); fi
  code=$(printf '%s' "$data" | curl "${args[@]}" "$COOLIFY_API$path") || code=000
  rm -f "$hdr"
  if [[ "$code" =~ ^2 ]]; then cat "$out"; rm -f "$out"; return 0; fi
  rm -f "$out"
  warn "Coolify API $method ${path%%\?*} returned HTTP $code"
  return 1
}

# json_kv KEY VALUE -> {"key":"KEY","value":"VALUE"} (python3 does the escaping)
json_kv() { python3 -c 'import json,sys; print(json.dumps({"key":sys.argv[1],"value":sys.argv[2]}))' "$1" "$2"; }

# set_version <instance> <version>: the Coolify setting the compose file uses for both images.
set_version() {
  local u
  u=$(service_uuid "$1")
  coolify PATCH "/services/$u/envs" "$(json_kv ORBIX_VERSION "$2")" >/dev/null \
    || coolify POST "/services/$u/envs" "$(json_kv ORBIX_VERSION "$2")" >/dev/null \
    || die "could not set ORBIX_VERSION in Coolify"
}

# service_deploy <instance>: Coolify re-renders the compose file + .env and (re)creates the containers.
service_deploy() { coolify POST "/deploy?uuid=$(service_uuid "$1")" >/dev/null || die "Coolify did not accept the deploy"; }
service_stop()   { coolify POST "/services/$(service_uuid "$1")/stop" >/dev/null || die "Coolify did not accept the stop"; }

# --- containers -----------------------------------------------------------------------------------
api_container() { printf 'api-%s' "$(service_uuid "$1")"; }
web_container() { printf 'web-%s' "$(service_uuid "$1")"; }

container_state() { docker inspect -f '{{.State.Status}}' "$1" 2>/dev/null || echo missing; }
container_tag() {
  local img
  img=$(docker inspect -f '{{.Config.Image}}' "$1" 2>/dev/null || true)
  [ -n "$img" ] && printf '%s' "${img##*:}"
}
# container_fresh_epoch <container>: when it was last created or started, whichever is later
# (a deploy recreates containers; a start after a stop, as in a restore, only restarts them).
container_fresh_epoch() {
  local c s e best=0
  for c in '{{.Created}}' '{{.State.StartedAt}}'; do
    s=$(docker inspect -f "$c" "$1" 2>/dev/null || true)
    e=$(date -d "$s" +%s 2>/dev/null || echo 0)
    (( e > best )) && best=$e
  done
  echo "$best"
}

# current_release <instance>: the version the api container runs (empty if none).
current_release() { container_tag "$(api_container "$1")" || true; }

# pull_image <image>: download it, trying 3 times. A download can fail on this server's side (network,
# unpacking a layer) while the image is fine, so docker's own reason is shown each time. It names
# only the public image and its layers.
pull_image() {
  local out try
  for try in 1 2 3; do
    out=$(docker pull -q "$1" 2>&1) && return 0
    warn "download of $1 failed (try $try of 3): $(grep -v '^[[:space:]]*$' <<< "$out" | tail -n1 | cut -c1-400)"
    (( try == 3 )) || sleep "$(( try * 5 ))"
  done
  return 1
}

# image_available <version>: both images present locally, or pulled now (public registry).
image_available() {
  local img
  for img in "$ORBIX_IMAGE_API:$1" "$ORBIX_IMAGE_WEB:$1"; do
    docker image inspect "$img" >/dev/null 2>&1 && continue
    pull_image "$img" || return 1
  done
}

# wait_switched <instance> <version> <since-epoch> <timeout>: Coolify has created the new
# containers - both on <version>, the api one created or started after <since-epoch> (so the old container's
# health is never mistaken for the new one's), the web one running. Whether the api container
# stays up is wait_healthy's job (it also notices one that keeps crashing).
wait_switched() {
  local api web start
  api=$(api_container "$1"); web=$(web_container "$1"); start=$SECONDS
  while (( SECONDS - start < $4 )); do
    if [ "$(container_tag "$api")" = "$2" ] && [ "$(container_tag "$web")" = "$2" ] \
       && [ "$(container_state "$web")" = running ] \
       && (( $(container_fresh_epoch "$api") >= $3 )); then
      return 0
    fi
    sleep 3
  done
  return 1
}

# wait_healthy <instance> <timeout-seconds>: readiness UP on the management port. Gives up early
# if the api container keeps crashing.
wait_healthy() {
  local port start body api restarts
  port=$(mgmt_port "$1"); api=$(api_container "$1"); start=$SECONDS
  while (( SECONDS - start < $2 )); do
    body=$(curl -fsS -m 5 "http://127.0.0.1:$port/actuator/health/readiness" 2>/dev/null || true)
    if [[ "$body" == *'"status":"UP"'* ]]; then
      return 0
    fi
    restarts=$(docker inspect -f '{{.RestartCount}}' "$api" 2>/dev/null || echo 0)
    if (( restarts >= 3 )); then return 1; fi
    sleep 3
  done
  return 1
}

maintenance_on()  { touch "$ORBIX_ROOT/$1/maintenance.flag"; }
maintenance_off() { rm -f "$ORBIX_ROOT/$1/maintenance.flag"; }

# smoke_ok <instance>: through nginx, as a user would: page 200, API without login 401.
smoke_ok() {
  local host page api
  host=$(public_host "$1")
  page=$(curl -s -o /dev/null -m 15 -w '%{http_code}' --resolve "$host:443:127.0.0.1" "https://$host/" || true)
  api=$(curl -s -o /dev/null -m 15 -w '%{http_code}' --resolve "$host:443:127.0.0.1" "https://$host/api/v1/me" || true)
  if [ "$page" = 200 ] && [ "$api" = 401 ]; then return 0; fi
  warn "smoke check: page=$page (want 200), api=$api (want 401)"
  return 1
}

# go_live <instance>: take the "updating" page down and check the instance as a user sees it.
# If the check fails, the page goes back up and this returns 1.
go_live() {
  maintenance_off "$1"
  if smoke_ok "$1"; then return 0; fi
  maintenance_on "$1"
  return 1
}

# switch_to <instance> <version>: set the version in Coolify, deploy, wait for the new containers
# and for health, then take the "updating" page down. Returns 1 if any step fails.
switch_to() {
  local since
  since=$(date +%s)
  set_version "$1" "$2"
  service_deploy "$1"
  wait_switched "$1" "$2" "$since" 600 || { warn "containers did not switch to $2"; return 1; }
  wait_healthy "$1" 900 || { warn "$2 did not become healthy"; return 1; }
  go_live "$1"
}

# state file: /opt/orbix/<instance>/deploy.state (KEY=VALUE, read with state_get)
state_file() { printf '%s' "$ORBIX_ROOT/$1/deploy.state"; }
state_get() {
  local f
  f=$(state_file "$1")
  [ -f "$f" ] || return 0
  grep -E "^$2=" "$f" | tail -n1 | cut -d= -f2- || true
}
state_write() { # state_write <instance> KEY=VALUE ...
  local f tmp
  f=$(state_file "$1"); shift
  tmp=$(mktemp "$f.XXXX")
  printf '%s\n' "$@" > "$tmp"
  chmod 644 "$tmp"
  mv -f "$tmp" "$f"
}

# Server-side record of every deploy/rollback/restore (not shown publicly).
log_event() {
  install -d -m 750 "$ORBIX_LOG_DIR"
  printf '%s %s\n' "$(date '+%Y-%m-%d %H:%M:%S %z')" "$*" >> "$ORBIX_LOG_DIR/deploy.log"
}

# Save the api container's recent log to a root-only file, for diagnosis ON the server.
save_app_log() {
  local f
  install -d -m 750 "$ORBIX_LOG_DIR"
  f="$ORBIX_LOG_DIR/$1-$(date +%Y%m%d-%H%M%S)-$2.log"
  docker logs --since 20m "$(api_container "$1")" > "$f" 2>&1 || true
  chmod 640 "$f"
  printf '%s' "$f"
}

lock_instance() { # holds an exclusive lock on fd 9 for the rest of the calling script
  exec 9>"/run/lock/orbix-$1.lock"
  flock -n 9 || die "another deploy, rollback or restore of '$1' is running"
}
