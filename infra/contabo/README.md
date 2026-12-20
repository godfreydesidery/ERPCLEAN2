# infra/contabo: OrbixERP server toolkit (jar + Angular, no Docker)

This folder holds what runs on the Contabo server. The runbook is [docs/runbooks/contabo-deploy.md](../../docs/runbooks/contabo-deploy.md); how the server itself was built is [docs/runbooks/contabo-server-setup.md](../../docs/runbooks/contabo-server-setup.md).

| Path | Installed to | What it is |
|---|---|---|
| `install.sh` | — | Installs or updates everything below (idempotent) |
| `bin/orbix-common.sh` | `/usr/local/lib/orbix/common.sh` | Shared helpers |
| `bin/orbix-deploy` | `/usr/local/sbin/` | Backup, switch release, restart, health check, automatic switch-back |
| `bin/orbix-rollback` | `/usr/local/sbin/` | Previous release; only if no migration ran |
| `bin/orbix-restore` | `/usr/local/sbin/` | Replace a database from a backup (server only) |
| `bin/orbix-refresh-uat` | `/usr/local/sbin/` | Load a client's data into UAT |
| `bin/orbix-backup` | `/usr/local/sbin/` | Database backup (nightly, predeploy, prerestore, manual) |
| `bin/orbix-status` | `/usr/local/sbin/` | One line per instance |
| `bin/orbix-setup-instance` | `/usr/local/sbin/` | Prepare a new instance (DB, settings, keys, certificate, nginx) |
| `bin/orbix-release-install` | `/usr/local/sbin/` | Verify and unpack an uploaded release |
| `bin/orbix-deploy-gate` | `/usr/local/sbin/` | The only program GitHub's deploy key may run |
| `sudoers/orbix-deploy` | `/etc/sudoers.d/` | Lets `deploy` run exactly four scripts as root |
| `systemd/` | `/etc/systemd/system/` | `orbix@.service`, nightly backup timer |
| `nginx/instance.conf.template` | `/usr/local/share/orbix/` | Per-instance site (Angular + `/api` + updating page) |
| `nginx/maintenance.html` | `/opt/orbix/shared/` | The "being updated" page |
| `host/` | (reference) | Host pieces set up by hand on 2026-12-20: Docker port firewall, PostgreSQL tuning, nginx for the Coolify panel |

Server layout:
```
/opt/orbix/releases/<version>/{api/orbixerp.jar, web/, RELEASE.txt}   shared, immutable
/opt/orbix/<instance>/current -> ../releases/<version>
/opt/orbix/<instance>/{keys/, backups/, deploy.state, maintenance.flag}
/etc/orbix/<instance>.env                                                 settings (root:orbix 640)
/var/log/orbix/deploy.log                                                 every deploy/rollback/restore
```
