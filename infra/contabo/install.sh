#!/bin/bash
# Install / update the OrbixERP server toolkit on the Contabo host. Run as root from a copy of
# infra/contabo/ on the server:
#   bash install.sh                                # install or update scripts, units, templates
#   bash install.sh --deploy-pubkey deploy.pub     # also (re)set the GitHub Actions deploy key
# Idempotent. Does not touch instances, databases, Coolify settings or running containers
# (use orbix-setup-instance for an instance). Needs Docker + Coolify (the panel) installed. See docs/runbooks/contabo-deploy.md.
set -euo pipefail
cd "$(dirname "$0")"
[ "$(id -u)" -eq 0 ] || { echo "run as root" >&2; exit 1; }

PUBKEY=""
while [ $# -gt 0 ]; do
  case "$1" in
    --deploy-pubkey) PUBKEY=${2:-}; shift 2 ;;
    *) echo "unknown option $1" >&2; exit 1 ;;
  esac
done

for c in docker python3 curl psql nginx certbot; do
  command -v "$c" >/dev/null || { echo "missing $c - see docs/runbooks/contabo-server-setup.md" >&2; exit 1; }
done

echo "== users"
# orbix: owns the instance folders; the api containers run as its uid/gid (JWT keys are its files).
id orbix  >/dev/null 2>&1 || useradd --system --home-dir /opt/orbix --shell /usr/sbin/nologin orbix
if ! id deploy >/dev/null 2>&1; then
  # A real shell is required for the SSH forced command to run; the key is restricted to
  # orbix-deploy-gate and the password is locked, so there is no interactive login.
  useradd --system --create-home --home-dir /home/deploy --shell /bin/bash deploy
  passwd -l deploy >/dev/null
fi

echo "== folders"
install -d -m 755 -o root   -g root   /opt/orbix /opt/orbix/shared
install -d -m 750 -o root   -g orbix  /etc/orbix
install -d -m 750 -o root   -g root   /var/log/orbix
install -d -m 755 -o root   -g root   /usr/local/lib/orbix /usr/local/share/orbix

echo "== scripts"
install -m 644 -o root -g root bin/orbix-common.sh /usr/local/lib/orbix/common.sh
for s in orbix-backup orbix-offsite orbix-deploy orbix-deploy-gate orbix-rollback orbix-restore \
         orbix-refresh-uat orbix-status orbix-setup-instance; do
  install -m 755 -o root -g root "bin/$s" "/usr/local/sbin/$s"
done
# replaced by the container setup (images from the registry, no uploaded releases):
rm -f /usr/local/sbin/orbix-backup.sh /usr/local/sbin/orbix-release-install

echo "== systemd units"
install -m 644 systemd/orbix-backup@.service systemd/orbix-backup@.timer /etc/systemd/system/
systemctl daemon-reload

echo "== templates (nginx site, Coolify compose) + updating page"
install -m 644 nginx/instance.conf.template /usr/local/share/orbix/instance.conf.template
install -m 644 coolify/instance-compose.yml /usr/local/share/orbix/instance-compose.yml
install -m 644 nginx/maintenance.html /opt/orbix/shared/maintenance.html

echo "== sudoers (deploy user)"
visudo -cqf sudoers/orbix-deploy
install -m 440 -o root -g root sudoers/orbix-deploy /etc/sudoers.d/orbix-deploy

if [ -n "$PUBKEY" ]; then
  echo "== deploy key"
  ssh-keygen -l -f "$PUBKEY" >/dev/null || { echo "not a valid public key: $PUBKEY" >&2; exit 1; }
  [ "$(wc -l < "$PUBKEY")" -le 1 ] || { echo "$PUBKEY must hold exactly one key" >&2; exit 1; }
  install -d -m 700 -o deploy -g deploy /home/deploy/.ssh
  printf 'restrict,command="/usr/local/sbin/orbix-deploy-gate" %s\n' "$(cat "$PUBKEY")" > /home/deploy/.ssh/authorized_keys
  chown deploy:deploy /home/deploy/.ssh/authorized_keys
  chmod 600 /home/deploy/.ssh/authorized_keys
  echo "deploy key set: $(ssh-keygen -l -f "$PUBKEY" | awk '{print $2}')"
fi

echo "== done"
