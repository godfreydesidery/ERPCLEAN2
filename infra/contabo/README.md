# infra/contabo: OrbixERP server toolkit (Docker images under Coolify, database on the host)

This folder holds what runs on the Contabo server. The runbook is [docs/runbooks/contabo-deploy.md](../../docs/runbooks/contabo-deploy.md); how the server itself was built is [docs/runbooks/contabo-server-setup.md](../../docs/runbooks/contabo-server-setup.md).

Each instance is a Coolify service with two containers, **api** (the jar) and **web** (the Angular
files on nginx). PostgreSQL 18 runs on the host. The images are built by the GitHub Actions
workflow "ERP release build" and pulled from `ghcr.io`.

| Path | Installed to | What it is |
|---|---|---|
| `install.sh` | — | Installs or updates everything below (idempotent) |
| `docker/api.Dockerfile` | (used by "ERP release build") | API image: the tested jar on Java 21 |
| `docker/web.Dockerfile`, `docker/web-nginx.conf` | (used by "ERP release build") | Web image: the Angular build on nginx |
| `coolify/instance-compose.yml` | `/usr/local/share/orbix/` | Compose file of one instance's Coolify service (ports, keys, limits) |
| `bin/orbix-common.sh` | `/usr/local/lib/orbix/common.sh` | Shared helpers (Coolify API, containers, health) |
| `bin/orbix-deploy` | `/usr/local/sbin/` | Backup, switch the images, health check, automatic switch-back |
| `bin/orbix-rollback` | `/usr/local/sbin/` | Previous version; only if no migration ran |
| `bin/orbix-restore` | `/usr/local/sbin/` | Replace a database from a backup (server only) |
| `bin/orbix-refresh-uat` | `/usr/local/sbin/` | Load a client's data into UAT |
| `bin/orbix-backup` | `/usr/local/sbin/` | Database backup (nightly, predeploy, prerestore, manual) |
| `bin/orbix-offsite` | `/usr/local/sbin/` | Encrypted off-server copies of the nightly backups (Backblaze B2) |
| `bin/orbix-status` | `/usr/local/sbin/` | One line per instance |
| `bin/orbix-setup-instance` | `/usr/local/sbin/` | Prepare an instance (DB, keys, Coolify service + settings, certificate, nginx) |
| `bin/orbix-deploy-gate` | `/usr/local/sbin/` | The only program GitHub's deploy key may run |
| `sudoers/orbix-deploy` | `/etc/sudoers.d/` | Lets `deploy` run exactly three scripts as root |
| `systemd/` | `/etc/systemd/system/` | Nightly backup timer |
| `nginx/instance.conf.template` | `/usr/local/share/orbix/` | Per-instance site (web container + `/api` + updating page) |
| `nginx/maintenance.html` | `/opt/orbix/shared/` | The "being updated" page |
| `host/` | (reference) | Host pieces set up by hand: Docker port firewall, PostgreSQL tuning + container access, nginx for the Coolify panel |

Server layout:
```
/etc/orbix/<instance>.conf                    Coolify service id, ports, host (no secrets)
/etc/orbix/offsite.rclone                     B2 key + encryption passwords (root 600)
/etc/orbix/coolify-api.token                  server-local Coolify API token (root 600)
/data/coolify/services/<uuid>/.env            the instance's settings, edited in the Coolify panel
/opt/orbix/<instance>/{keys/, backups/, deploy.state, maintenance.flag}
/var/log/orbix/deploy.log                     every deploy/rollback/restore
```
