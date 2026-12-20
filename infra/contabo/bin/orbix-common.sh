# shellcheck shell=bash disable=SC2034  # SC2034: constants are used by the scripts that source this file
# Shared helpers for the OrbixERP server toolkit. Installed to /usr/local/lib/orbix/common.sh and
# sourced by every orbix-* command. See docs/runbooks/contabo-deploy.md.
#
# Output of these commands is shown in GitHub Actions logs, and the repository is PUBLIC: print
# versions, timings and health only. Never print settings, passwords, application logs or data.

set -euo pipefail

ORBIX_ROOT=/opt/orbix
ORBIX_RELEASES=$ORBIX_ROOT/releases
ORBIX_INCOMING=$ORBIX_ROOT/incoming
ORBIX_ETC=/etc/orbix
ORBIX_LOG_DIR=/var/log/orbix
ORBIX_DOMAIN_SUFFIX=orbixsystems.app

die()  { echo "ERROR: $*" >&2; exit 1; }
info() { echo "==> $*"; }
warn() { echo "WARNING: $*" >&2; }

require_root() { [ "$(id -u)" -eq 0 ] || die "this command must run as root"; }

valid_instance_name() { [[ "${1:-}" =~ ^[a-z][a-z0-9-]{1,30}$ ]]; }

# Release ids: 1.13.0 (normal) or main-<8 hex> (the first hand-built UAT release).
valid_version() { [[ "${1:-}" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ || "${1:-}" =~ ^main-[0-9a-f]{8}$ ]]; }

require_instance() {
  valid_instance_name "${1:-}" || die "invalid instance name"
  [ -f "$ORBIX_ETC/$1.env" ] && [ -d "$ORBIX_ROOT/$1" ] \
    || die "instance '$1' is not set up on this server"
}

# env_value <instance> <KEY>: a value from /etc/orbix/<instance>.env, surrounding quotes removed.
env_value() {
  local line
  line=$(grep -E "^$2=" "$ORBIX_ETC/$1.env" | tail -n1 || true)
  line=${line#*=}
  line=${line%\"}
  line=${line#\"}
  printf '%s' "$line"
}

mgmt_port() {
  local p
  p=$(env_value "$1" ERP_MANAGEMENT_PORT)
  [[ "$p" =~ ^[0-9]+$ ]] || die "ERP_MANAGEMENT_PORT missing in $ORBIX_ETC/$1.env"
  printf '%s' "$p"
}

public_host() {
  local h
  h=$(env_value "$1" ORBIX_PUBLIC_HOST)
  printf '%s' "${h:-erp-$1.$ORBIX_DOMAIN_SUFFIX}"
}

db_name() { printf 'erp_%s' "${1//-/_}"; }
db_role() {
  local r
  r=$(env_value "$1" ERP_DB_USER)
  printf '%s' "${r:-$(db_name "$1")}"
}

psql_db() { # psql_db <instance> <sql>: one value, as the postgres superuser (peer auth)
  sudo -u postgres psql -X -d "$(db_name "$1")" -tAc "$2"
}

db_reachable() { psql_db "$1" "select 1" >/dev/null 2>&1; }

db_table_count() {
  psql_db "$1" "select count(*) from pg_tables where schemaname='public'" 2>/dev/null || echo 0
}

# Migration state. "rank" changes whenever ANY migration row is added (versioned or repeatable),
# which is what decides whether switching back to the previous jar is safe.
schema_rank() {
  psql_db "$1" "select coalesce(max(installed_rank),0) from flyway_schema_history" 2>/dev/null || echo 0
}
schema_version() {
  local v
  v=$(psql_db "$1" "select coalesce(max(version::int),0) from flyway_schema_history where success and version ~ '^[0-9]+\$'" 2>/dev/null || echo "?")
  printf 'V%s' "$v"
}

current_release() {
  local l=$ORBIX_ROOT/$1/current
  if [ -L "$l" ]; then basename "$(readlink "$l")"; fi
}

release_ok() { [ -f "$ORBIX_RELEASES/$1/api/orbixerp.jar" ] && [ -f "$ORBIX_RELEASES/$1/web/index.html" ]; }

# switch_release <instance> <release>: atomic swap of the 'current' link.
switch_release() {
  ln -sfn "$ORBIX_RELEASES/$2" "$ORBIX_ROOT/$1/current.new"
  mv -T "$ORBIX_ROOT/$1/current.new" "$ORBIX_ROOT/$1/current"
}

maintenance_on()  { touch "$ORBIX_ROOT/$1/maintenance.flag"; }
maintenance_off() { rm -f "$ORBIX_ROOT/$1/maintenance.flag"; }

# wait_healthy <instance> <timeout-seconds>: readiness UP on the management port.
wait_healthy() {
  local port start state body
  port=$(mgmt_port "$1")
  start=$SECONDS
  while (( SECONDS - start < $2 )); do
    body=$(curl -fsS -m 5 "http://127.0.0.1:$port/actuator/health/readiness" 2>/dev/null || true)
    if [[ "$body" == *'"status":"UP"'* ]]; then
      return 0
    fi
    state=$(systemctl is-active "orbix@$1" 2>/dev/null || true)
    if [ "$state" = failed ]; then return 1; fi
    sleep 3
  done
  return 1
}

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

# Save the instance's recent application log to a root-only file, for diagnosis ON the server.
save_app_log() {
  local f
  install -d -m 750 "$ORBIX_LOG_DIR"
  f="$ORBIX_LOG_DIR/$1-$(date +%Y%m%d-%H%M%S)-$2.log"
  journalctl -u "orbix@$1" --since "-20min" --no-pager -o short-iso > "$f" 2>&1 || true
  chmod 640 "$f"
  printf '%s' "$f"
}

lock_instance() { # holds an exclusive lock on fd 9 for the rest of the calling script
  exec 9>"/run/lock/orbix-$1.lock"
  flock -n 9 || die "another deploy, rollback or restore of '$1' is running"
}
