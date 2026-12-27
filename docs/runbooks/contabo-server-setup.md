# Contabo server: how it was built, and how to rebuild it

This records how the Contabo server that hosts OrbixERP was built on 2026-12-20, so it can be
checked, repaired, or rebuilt from nothing. Releases and deploys are in a separate runbook:
[contabo-deploy.md](contabo-deploy.md). The server files referenced here are in
[`infra/contabo/`](../../infra/contabo/).

> **The repository is public.** Never add a password, key, token, or client figure to this
> file. Secrets live only on the server and in the owner's local `secrets/contabo-5.183.32.37/`
> folder, which is not committed.

## 1. What is on the server

| Item | Value |
|---|---|
| Provider / host | Contabo Cloud VPS, `5.183.32.37` (hostname `vmi3859185`) |
| Size | 6 vCPU, 11 GB RAM, 193 GB NVMe, x86_64 |
| OS | Ubuntu 24.04 LTS, timezone `Africa/Dar_es_Salaam` (EAT) |
| Web front | nginx 1.24 + certbot (Let's Encrypt), ports 80/443 |
| Database | PostgreSQL 18 (PGDG) on the host: localhost + Docker's host address 10.0.0.1 only, tuned (§7) |
| ERP | Per instance, a Coolify service with two containers: **api** (jar, Java 21) and **web** (Angular on nginx). Images from `ghcr.io`; see [contabo-deploy.md](contabo-deploy.md) |
| Panel | Coolify v4 at `https://panel.orbixsystems.app`, behind nginx (its own proxy is off). Manages the ERP containers; its API is server-local only |
| Docker | Installed by Coolify. Runs Coolify and the ERP containers; never PostgreSQL |
| Java on the host | OpenJDK 21 was installed for the first, hand-made UAT; no longer needed by the ERP (Java is inside the api image) |

Addresses (Cloudflare, zone `orbixsystems.app`, all **DNS only / grey cloud**):

| Name | Purpose |
|---|---|
| `panel` | Coolify dashboard |
| `erp-uat` | UAT instance (live) |
| `erp-kilimanjaro`, `erp-group` | Client instances (records exist; instances not set up yet) |
| `app` | **Not this server.** The Orbix App PWA, proxied by Cloudflare. Never change it from here. |

Open ports from the internet: **22, 80, 443 only.** Everything else is localhost or blocked (§5).

The server's SSH host-key fingerprints are public; check them on the first connection from a new machine:

| Type | Fingerprint |
|---|---|
| ED25519 | `SHA256:S2RWXrR/mDytUgsUObac5Pb7eoyL5Id/dtzpsvrdy74` |
| ECDSA | `SHA256:EHfXuFMMLvmzGo4Wtmueq2gDmzsFlkV88Va4nuVCYLo` |
| RSA | `SHA256:GEwe5wiFR41wxPJMHGfevjP2vrMlnA/LXKeMdx94QEQ` |

To check them on the server: `for k in /etc/ssh/ssh_host_*_key.pub; do ssh-keygen -lf $k; done`.
A **changed** fingerprint on a later connection means a different machine is answering. Stop and
investigate; do not accept it.

## 2. Before you start

- A Contabo customer account.
- Access to the Cloudflare zone `orbixsystems.app`, or a person who has it. A message template is in §4.
- The local secrets folder `secrets/contabo-5.183.32.37/`. Its `README.md` lists every file.
  The root folder `secrets/` is **not** covered by `.gitignore`. It is excluded locally through
  `.git/info/exclude` (`/secrets/`); check this on any new clone before putting files in it.

## 3. Order the server and get SSH access

1. In Contabo, order a Cloud VPS: about 6 vCPU, 12 GB RAM and NVMe, image **Ubuntu 24.04 LTS**, a strong root password.
2. On the Windows PC, create the key. It must be PEM format with no passphrase, because the owner's tools use Windows' built-in
   `ssh` non-interactively:
   ```powershell
   ssh-keygen -t rsa -b 4096 -m PEM -N '""' -f "$HOME\.ssh\contabo-erp.pem"
   ```
3. Install the public half using the root password, once:
   ```powershell
   type "$HOME\.ssh\contabo-erp.pem.pub" | ssh root@<IP> "mkdir -p ~/.ssh && chmod 700 ~/.ssh && cat >> ~/.ssh/authorized_keys && chmod 600 ~/.ssh/authorized_keys"
   ssh -i "$HOME\.ssh\contabo-erp.pem" root@<IP> hostname      # must log in without a password
   ```
4. Copy the key pair to `secrets/contabo-5.183.32.37/ssh/`.
5. Update and set the clock:
   ```bash
   apt-get update && apt-get -y upgrade
   timedatectl set-timezone Africa/Dar_es_Salaam
   ```

**Open item:** SSH still accepts passwords. Ubuntu's `50-cloud-init.conf` sets
`PasswordAuthentication yes`, and as the first match it overrides `60-cloudimg-settings.conf`.
Root login is allowed. Once key login is confirmed, set it to `no` in `50-cloud-init.conf` and run `systemctl reload ssh`.
Keep a second session open while testing.

## 4. DNS (Cloudflare)

For each name, add an **A** record pointing to the server IP, with **Proxy status: DNS only (grey cloud)** and TTL
Auto. Certbot needs the real IP. With Cloudflare's orange cloud it would also need SSL mode
"Full (strict)", which this setup does not use. Template message for whoever holds Cloudflare:

```
Please add an A record in orbixsystems.app: Name <name>, IPv4 <IP>, Proxy status DNS only
(grey cloud), TTL Auto. Do not change or delete existing records, especially "app" and "panel".
```
Check: `Resolve-DnsName <name>.orbixsystems.app -Server 1.1.1.1` must return the server IP. A
Cloudflare address means the record is proxied.

## 5. Coolify (panel) and the Docker port firewall

Coolify is required: the ERP instances are Coolify services, and the deploy scripts drive Coolify
through its API.

1. Install it. This also installs Docker:
   ```bash
   curl -fsSL https://cdn.coollabs.io/coolify/install.sh | bash
   ```
2. **Within 10 minutes**, open `http://<IP>:8000` and create the admin account. The first visitor
   becomes admin. If the window passes, run `docker restart coolify` and try again. Choose
   **"This Machine (localhost)"**. Lost the password? Run:
   `ssh -t -i <key> root@<IP> "docker exec -it coolify php artisan root:reset-password"`.
3. Copy `/data/coolify/source/.env` to `secrets/.../coolify/coolify-source.env`. It is needed to restore Coolify.
4. **Turn off Coolify's own proxy (Traefik)**, so nginx can own ports 80/443:
   1. In the dashboard, go to Servers → localhost → Proxy → **Stop Proxy**.
   2. Record the type as None. On 2026-12-20 this was done in Coolify's database, after saving the row to
      `/root/coolify-server-proxy-backup-<timestamp>.json`:
      ```bash
      docker exec coolify-db psql -U coolify -d coolify -c \
        "update servers set proxy = jsonb_set(proxy::jsonb, '{type}', '\"NONE\"')::json where name='localhost';"
      ```
5. **Block Coolify's ports from the internet.** **Docker bypasses ufw:** a port published by a
   container is reachable even with ufw enabled. The rules therefore live in the `DOCKER-USER` chain,
   matched on the *original* destination port, because Docker has already rewritten it by then:
   ```bash
   install -m 755 infra/contabo/host/orbix-docker-firewall.sh /usr/local/sbin/
   install -m 644 infra/contabo/host/orbix-docker-firewall.service /etc/systemd/system/
   systemctl daemon-reload && systemctl enable --now orbix-docker-firewall
   ```
   This blocks TCP 8000/6001/6002/8080 on `eth0` (IPv4 + IPv6) and is reapplied after every boot and
   Docker restart. ufw stays **inactive**: the only process listening directly on the host is sshd.
   (The ERP containers publish their ports on `127.0.0.1` only, so they need no rule here.)
6. **Coolify API for the deploy scripts (server-local only).** Done on 2026-12-20; backups of the
   rows changed are in `/root/coolify-api-before-<timestamp>.sql`.
   1. Turn the API on: Settings → Advanced → **API Access** (it was done in the database:
      `update instance_settings set is_api_enabled=true`).
   2. Create a token with **read, write, deploy** only (no delete, no root, no read:sensitive):
      Keys & Tokens → API tokens. Save it as `/etc/orbix/coolify-api.token` (root, 600) and copy it to
      `secrets/.../coolify/coolify-api.token`.
   3. Make a project **OrbixERP**; its id goes in `/etc/orbix/coolify-project.uuid`, and the
      `localhost` server's id in `/etc/orbix/coolify-server.uuid` (root, 600). On this server:
      project `d3eqaasperqoeafsq9hj0y3t`, server `5tx1hnleusyfsp5buz0bgbbs` (ids, not secrets).
   4. The panel's nginx site refuses `/api/v1/` from the internet (`location ^~ /api/v1/ { return 403; }`,
      already in `infra/contabo/host/nginx-panel.orbixsystems.app`). The scripts call
      `http://127.0.0.1:8000/api/v1` directly.

## 6. nginx and certificates

1. If Coolify's proxy is still holding 80/443, install nginx **without starting it**:
   ```bash
   printf '#!/bin/sh\nexit 101\n' > /usr/sbin/policy-rc.d && chmod +x /usr/sbin/policy-rc.d
   apt-get install -y nginx certbot python3-certbot-nginx
   rm -f /usr/sbin/policy-rc.d
   systemctl enable --now certbot.timer      # TRAP: policy-rc.d also stopped this timer starting
   ```
   On a clean server without Coolify, a plain `apt-get install -y nginx certbot python3-certbot-nginx` is enough.
2. Shared pieces:
   ```bash
   install -m 644 infra/contabo/host/nginx-websocket-upgrade.conf /etc/nginx/conf.d/websocket-upgrade.conf
   install -m 644 infra/contabo/host/nginx-00-default /etc/nginx/sites-available/00-default
   rm -f /etc/nginx/sites-enabled/default
   ln -s /etc/nginx/sites-available/00-default /etc/nginx/sites-enabled/
   ```
   `00-default` drops requests for unknown names, including the bare IP, so nothing is served to them.
3. Panel site (only with Coolify): `infra/contabo/host/nginx-panel.orbixsystems.app` is the file as
   certbot left it. On a rebuild, start from the HTTP-only part and let certbot add HTTPS:
   ```bash
   certbot --nginx -d panel.orbixsystems.app --non-interactive --agree-tos --register-unsafely-without-email --redirect
   ```
   Then in Coolify, go to Settings and set **Instance's Domain** = `https://panel.orbixsystems.app`.
   The panel forwards `/` → `127.0.0.1:8000`, `/app` → `6001` (realtime) and `/terminal/ws` → `6002`.
4. ERP sites are created by `orbix-setup-instance` (see [contabo-deploy.md](contabo-deploy.md)).
5. Check: `certbot renew --dry-run` must succeed, and `systemctl list-timers certbot.timer` must show a next run.

## 7. PostgreSQL 18

1. Install from the official PostgreSQL repository. Ubuntu itself ships only 16:
   ```bash
   apt-get install -y postgresql-common
   /usr/share/postgresql-common/pgdg/apt.postgresql.org.sh -y
   apt-get install -y postgresql-18
   ```
2. Tuning and timezone (`shared_buffers 2GB`, `effective_cache_size 6GB`, `work_mem 16MB`, NVMe
   costs, slow-query log at 2 s, `Africa/Dar_es_Salaam`):
   ```bash
   install -o postgres -g postgres -m 644 infra/contabo/host/postgresql-orbix-tuning.conf \
     /etc/postgresql/18/main/conf.d/orbix-tuning.conf
   systemctl restart postgresql@18-main
   ```
   The memory budget assumes three ERP JVMs plus Coolify. Recheck it if instances are added.
3. **Let the ERP containers in, and nobody else.** The tuning file above also sets
   `listen_addresses = 'localhost,10.0.0.1'` (10.0.0.1 is Docker's host address, `docker0`; it is
   private and not reachable from the internet). Then:
   ```bash
   cat infra/contabo/host/pg_hba-orbix.conf >> /etc/postgresql/18/main/pg_hba.conf
   install -d /etc/systemd/system/postgresql@18-main.service.d
   install -m 644 infra/contabo/host/postgresql-after-docker.conf \
     /etc/systemd/system/postgresql@18-main.service.d/after-docker.conf
   systemctl daemon-reload && systemctl restart postgresql@18-main
   ```
   The `pg_hba` line lets Docker networks (all inside `10.0.0.0/8`, per `/etc/docker/daemon.json`)
   connect with a password, and only to the database named like the role (`sameuser`). The
   drop-in starts PostgreSQL after Docker so `docker0` exists when it binds. Never open 5432 on `eth0`.

**Why 18:** Kilimanjaro runs 15 and the Group instance already runs 18. Restoring 15 → 18 works
(tested on 2026-12-20). An 18-format dump **cannot** be restored into 15. Flyway logs "PostgreSQL 18
is newer than this version of Flyway"; this is a known, harmless warning.

## 8. The ERP toolkit

```bash
bash infra/contabo/install.sh --deploy-pubkey <github deploy key .pub>
```
From here, follow [contabo-deploy.md](contabo-deploy.md): `orbix-setup-instance` per instance,
restore the client's database, then deploy a version.

**UAT history:**
- 2026-12-20, first set up by hand as a jar under systemd (`orbix@uat`, Java on the host). It runs a
  copy of a client database restored from a December backup (PostgreSQL 15 → 18, migrated forward on
  first start), with the bootstrap turned off.
- 2026-12-20, same day, moved to containers under Coolify with `orbix-setup-instance uat ...
  --settings-from /etc/orbix/uat.env`, then `orbix-deploy uat main-ba08883d`. The images for
  `main-ba08883d` were built on the server from the hand-made release (later versions come from
  GitHub).
- 2026-12-21, the jar setup's leftovers were removed: the `orbix@.service` unit and its `orbix@uat`
  drop-in, `/opt/orbix/releases/`, the `/opt/orbix/uat/current` link, `/etc/orbix/uat.env` (and its
  copy in `/root/orbix-setup/pre-docker/`), and the jar build folder. They are packed in
  `/root/orbix-setup/removed-plain-jar-20261221*.tgz` (root only) in case anything is needed.
- Tested the same day: a never-built version is refused, a broken version goes back by itself, and
  rollback works.

## 9. Verify the whole server

From a PC outside the server:
```bash
for p in 22 80 443 5432 6001 6002 8000 8080 8083 9103 8183; do (exec 3<>/dev/tcp/<IP>/$p) 2>/dev/null && echo "$p OPEN" || echo "$p closed"; done
# expected: only 22, 80, 443 open
curl -s -o /dev/null -w "%{http_code}\n" https://panel.orbixsystems.app/login        # 200
curl -s -o /dev/null -w "%{http_code}\n" https://panel.orbixsystems.app/api/v1/version  # 403 (API is server-local)
curl -s -o /dev/null -w "%{http_code}\n" https://erp-uat.orbixsystems.app/           # 200
curl -s -o /dev/null -w "%{http_code}\n" https://erp-uat.orbixsystems.app/api/v1/me  # 401
curl -s -o /dev/null -w "%{http_code}\n" -m 5 http://<IP>/                           # 000 (dropped)
```
On the server:
```bash
orbix-status
systemctl is-enabled certbot.timer orbix-docker-firewall orbix-backup@uat.timer
pg_lsclusters
ss -ltn | grep 5432          # 127.0.0.1, 10.0.0.1 and ::1 only
```

## 10. Rebuilding after losing the server

1. Follow §3–§8 on a new VPS. Then update the DNS records (§4) to the new IP, and update the
   `DEPLOY_HOST` variable and the `DEPLOY_KNOWN_HOSTS` secrets in GitHub.
2. For each instance, run `orbix-setup-instance` with `--jwt-keys-from` the keys in the secrets
   folder (this keeps logins valid) and `--settings-from` its settings file from the secrets folder
   (so the settings and database password come back). Put the Coolify API token and ids back in
   `/etc/orbix/` first (§5).
3. Restore each database from its latest backup with `orbix-restore ... --release <version>`; the
   images come from `ghcr.io`, so any built version can be used.
   To get a backup that was on the lost server, put `offsite.rclone` from the secrets folder in
   `/etc/orbix/` (root, 600), then use `orbix-offsite list` and `orbix-offsite fetch`.
4. **Until `orbix-offsite setup` has been run, backups live only on this server** and losing it loses
   them. See "Off-server backup copies" in the deploy runbook.

## 11. Full inventory (as of 2026-12-20)

### Users
| User | Home / shell | Purpose |
|---|---|---|
| `root` | — | Operator access with the `contabo-erp.pem` key (password login still on, see §3) |
| `orbix` (uid 999, gid 987) | `/opt/orbix`, `nologin` | Owns the instance folders and JWT keys; the api containers run as this uid/gid |
| `deploy` | `/home/deploy`, bash with locked password | GitHub Actions; key forced to `orbix-deploy-gate`. Created by `install.sh` (deploy key not set yet) |
| `postgres` | — | PostgreSQL; backups and restores run as this user |

### Folders and files
| Path | Owner / mode | What |
|---|---|---|
| `/opt/orbix/<instance>/keys/` | orbix, 700 | JWT signing keys (`private.pem` 600, `public.pem` 644), mounted read-only into the api container |
| `/opt/orbix/<instance>/backups/` | root, 700 | `erp_<instance>_<tag>_<timestamp>.dump` |
| `/opt/orbix/<instance>/deploy.state`, `maintenance.flag` | root | Last deploy record / "updating" page switch |
| `/opt/orbix/shared/maintenance.html` | root | The "being updated" page |
| `/etc/orbix/<instance>.conf` | root, 644 | Instance facts for the scripts: Coolify service id, ports, host (no secrets) |
| `/etc/orbix/offsite.rclone` | root, 600 | Backblaze key and the encryption passwords of the off-server copies (a secret; copy kept in the secrets folder) |
| `/etc/orbix/coolify-api.token` | root, 600 | Coolify API token (a secret) |
| `/etc/orbix/coolify-project.uuid`, `coolify-server.uuid` | root, 600 | Coolify ids used by `orbix-setup-instance` |
| `/data/coolify/services/<uuid>/` | root (parent 700) | Coolify's files for an instance: `docker-compose.yml` (generated) and `.env` = its settings, including the DB password (a secret) |
| `/usr/local/share/orbix/` | root | Templates: nginx site, Coolify compose file |
| `/var/log/orbix/deploy.log` | root, 750 dir | Every deploy, rollback and restore; failed-deploy application logs next to it |
| `/etc/nginx/sites-available/` | root | `00-default`, `panel.orbixsystems.app`, `erp-uat.orbixsystems.app` |
| `/etc/nginx/conf.d/websocket-upgrade.conf` | root | Shared WebSocket map |
| `/etc/postgresql/18/main/conf.d/orbix-tuning.conf` | postgres | Tuning, timezone, `listen_addresses` |
| `/etc/postgresql/18/main/pg_hba.conf` | postgres | Stock file + the OrbixERP container line at the end |
| `/etc/systemd/system/postgresql@18-main.service.d/after-docker.conf` | root | Start PostgreSQL after Docker |
| `/etc/letsencrypt/live/<name>/` | root | Certificates: `panel` and `erp-uat`, both valid until 2027-03-20, renewed automatically |
| `/data/coolify/` | root | Coolify (its `source/.env` is a secret) |
| `/usr/local/sbin/orbix-docker-firewall.sh` | root | Docker port block (§5) |
| `/root/coolify-server-proxy-backup-20261220-144031.json` | root | Coolify proxy setting before it was set to None |
| `/root/orbix-setup/` | root | Setup work files of 2026-12-20 (toolkit copies, `capi` API helper) and `removed-plain-jar-20261221*.tgz`, the removed jar setup (contains the old settings file, so a secret) |
| `/root/coolify-api-before-*.sql`, `/root/nginx-panel-backup-*`, `/root/pg_hba.conf.backup-*` | root | Copies taken before the Coolify API, panel site and pg_hba changes |

### Services, containers and timers
| Unit / container | State | What |
|---|---|---|
| Coolify service `uat` (project OrbixERP) | running | `api-<uuid>` (jar, limit 1.8 GB, user orbix) and `web-<uuid>` (nginx, 64 MB) |
| `orbix-backup@uat.timer` | enabled | Nightly backup at 02:00 EAT (keeps 14 days) until the owner's backup plan replaces it |
| `postgresql@18-main` | enabled | PostgreSQL 18 |
| `nginx` | enabled | Web front |
| `certbot.timer` | enabled | Certificate renewal, twice a day |
| `orbix-docker-firewall` | enabled | Docker port block |
| `docker` + Coolify containers | running | `coolify`, `coolify-db`, `coolify-redis`, `coolify-sentinel` (Coolify v4.7.13) |
| `apt-daily-upgrade.timer` | enabled | Ubuntu unattended security updates (Ubuntu default) |

### Ports
| Port | Bound to | Service |
|---|---|---|
| 22 | all | sshd |
| 80, 443 | all | nginx |
| 5432 | 127.0.0.1, ::1, 10.0.0.1 (docker0) | PostgreSQL 18 |
| 8081 / 9101 / 8181 | 127.0.0.1 | (reserved) kilimanjaro api / health / web |
| 8082 / 9102 / 8182 | 127.0.0.1 | (reserved) group api / health / web |
| 8083 / 9103 / 8183 | 127.0.0.1 | UAT api / health / web containers |
| 8000, 6001, 6002 | Docker, blocked on eth0 | Coolify dashboard / realtime / terminal (reached through nginx) |

### Databases
| Database | Owner role | Instance |
|---|---|---|
| `erp_uat` | `erp_uat` | UAT |
| `postgres` | `postgres` | System |

Each instance has its own role, which owns only its own database. `PUBLIC` has no access. From
the containers, a role can only open the database of the same name (`pg_hba` `sameuser`).

## 12. Everyday operations (on the server, as root)

| Task | Command |
|---|---|
| Connect | `ssh -i <secrets>/ssh/contabo-erp.pem root@5.183.32.37` |
| Everything at a glance | `orbix-status` |
| Application log (live) | Coolify panel → OrbixERP → uat → **Logs**; or `docker logs -f api-<uuid>` (uuid in `/etc/orbix/uat.conf`) |
| Application log (since a time) | `docker logs --since "2026-12-20T17:00:00" api-<uuid>` |
| Restart an instance | Coolify panel → **Restart** (same version) |
| Change an instance setting | Coolify panel → **Environment Variables** → edit → Restart. Then copy `/data/coolify/services/<uuid>/.env` to the secrets folder |
| Change ports / memory limit | Re-run `orbix-setup-instance` with the new values (re-renders the compose file and nginx site), then Restart |
| Back up now | `orbix-backup uat manual` |
| Off-server copies | `orbix-offsite list uat`; `orbix-offsite fetch uat <file> <folder>` |
| List backups | `ls -lh /opt/orbix/uat/backups/` |
| Restore | `orbix-restore uat <file> --confirm uat [--release <version>]` (see the deploy runbook) |
| Copy a backup to the PC | `scp -i <key> root@5.183.32.37:/opt/orbix/uat/backups/<file> .` |
| Database shell | `sudo -u postgres psql -d erp_uat` |
| nginx test / reload | `nginx -t && systemctl reload nginx` |
| Certificates | `certbot certificates`; test renewal with `certbot renew --dry-run` |
| Disk space | `df -h /`; old images: `docker images \| grep orbixerp` (remove with `docker rmi` only versions no instance runs and you will not roll back to; they can be pulled again) |
| Ubuntu updates | `apt-get update && apt-get -y upgrade`. If `/var/run/reboot-required` exists, reboot in a quiet window; everything restarts by itself |
| Deploy history | `cat /var/log/orbix/deploy.log` |
| All containers | `docker ps`; Coolify itself restarts with `docker restart coolify` (the ERP containers keep running) |
| Call the Coolify API by hand | `/root/orbix-setup/capi GET /services` (never paste its output anywhere public) |

## 13. Secrets: names and locations only

Values are never written in the repository.

| Secret | Where it lives |
|---|---|
| Root SSH key `contabo-erp.pem` (+ `.pub`) | Owner's PC `%USERPROFILE%\.ssh\` and `secrets/contabo-5.183.32.37/ssh/` |
| Contabo root password | Owner's password manager |
| Contabo customer login | Owner's password manager |
| Coolify admin login (owner's email + password) | Owner's password manager |
| Coolify `APP_KEY`, DB and Redis passwords | Server `/data/coolify/source/.env`; copy in `secrets/.../coolify/coolify-source.env` |
| UAT settings incl. `ERP_DB_PASSWORD` | Coolify (panel → OrbixERP → uat → Environment Variables), written to `/data/coolify/services/<uuid>/.env`; copy in `secrets/.../uat/uat.env` |
| Coolify API token (deploy scripts) | Server `/etc/orbix/coolify-api.token`; copy in `secrets/.../coolify/coolify-api.token` |
| UAT JWT signing keys | Server `/opt/orbix/uat/keys/`; copy in `secrets/.../uat/jwt-keys/` |
| UAT logins | A client copy is loaded: the client's own user accounts as of the backup date |
| GitHub deploy key (to be created) | `secrets/.../github-deploy/`; private half also as the GitHub environment secret `DEPLOY_SSH_KEY` |
| Cloudflare access | Whoever manages the `orbixsystems.app` zone |

## 14. Traps found while building it

| Trap | What happens | Fix used |
|---|---|---|
| Docker vs ufw | Container ports bypass ufw | `DOCKER-USER` rules (§5) |
| `policy-rc.d` during install | Also stops `certbot.timer` from starting, so certificates would silently expire | `systemctl enable --now certbot.timer` |
| Coolify registration window | First visitor within 10 min becomes admin | Register immediately; `docker restart coolify` to reopen |
| Coolify proxy on 80/443 | nginx cannot start | Stop the proxy and set type None (§5) |
| postgres cannot read `/root` | `pg_restore` fails with "Permission denied" | Stage dumps under `/var/lib/postgresql/` (`orbix-restore` does this) |
| SSH password login | Still on after setup (cloud-init file wins) | §3 open item |
| Cloudflare orange cloud | Certbot gets a Cloudflare IP; HTTPS mismatches | Keep ERP/panel records DNS only |
| `secrets/` not in `.gitignore` | Secrets folder could be committed | Local `.git/info/exclude`; check every clone |
| Coolify API text fields | Descriptions with `:` or `;` are rejected ("may only contain letters…") | Plain words and `-` only |
| Coolify GET on action endpoints | `deploy`, `stop`, `start` answer "This endpoint has changed to a POST request" | Use POST |
| `${VAR}` in a compose `image:` | Coolify does not create that setting by itself | The deploy script creates `ORBIX_VERSION` when missing (a 404 warning on the first deploy is expected) |
| Coolify keeps stopped containers | A start after a stop does not re-create them, so "created after" checks miss it | Scripts compare the later of created/started time |
| Restore into a never-started instance | Coolify refuses to stop a service that was never started (HTTP 400), so `orbix-restore` stopped before touching the database (the first migration worked around it by deploying to the empty database first) | `orbix-restore` stops only when the api container is running or restarting |
| A crashing container is rarely "running" | Waiting for `running` before checking health would hang | Wait for the new container to exist; health check stops after 3 restarts |
| `curl -H @<(...)` inside an array | The pipe is closed before curl runs ("error encountered when reading a file") | Token header in a root-only temp file, deleted after the call |
| Alpine Java image (`eclipse-temurin:21-jre-alpine`) | Spring start-up was about 3½ times slower (412 s against 117 s on UAT), with about a third of the CPU in the kernel (musl) | API image uses Ubuntu-based `eclipse-temurin:21-jre` (from 1.13.1). Do not switch back to `-alpine` to save space |
