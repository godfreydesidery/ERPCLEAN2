# Contabo server: releases and deploys (jar + Angular, GitHub Actions)

How OrbixERP is released and deployed on the Contabo server `5.183.32.37`. The jar runs as a
systemd service, the Angular build is served by nginx, and PostgreSQL 18 runs on the host. There
is no Docker in the ERP path. Server toolkit: [`infra/contabo/`](../../infra/contabo/).

| Instance | Address | Jar / health port | Database |
|---|---|---|---|
| `uat` | https://erp-uat.orbixsystems.app | 8083 / 9103 | `erp_uat` |
| `kilimanjaro` (not set up yet) | https://erp-kilimanjaro.orbixsystems.app | 8081 / 9101 | `erp_kilimanjaro` |
| `group` (not set up yet) | https://erp-group.orbixsystems.app | 8082 / 9102 | `erp_group` |

## 0. Branches: what can be deployed from where

```
feat/<topic>  ──PR──►  develop  ──PR (owner merges)──►  main  ──"ERP release build"──►  erp-v1.13.0
(work)                (integration,                    (release              (tag on the exact
                       CI on every push)                branch)               commit that was built)
                                                          │
                                                          └─ only branch that can be built AND deployed
```

| Branch / tag | Role | Can it reach a server? |
|---|---|---|
| `feat/**`, `fix/**`, `chore/**`, `docs/**` | Day-to-day work, always branched off `develop` | **No.** CI runs; nothing deploys |
| `develop` | Integration; PRs from work branches merge here | **No** |
| `main` | Release branch. Only `develop` → `main` PRs, merged by the owner. Never committed to directly | **Yes**, and only from here |
| `erp-v<version>` tags | Created by "ERP release build" on the commit it built | Identifies exactly what a release contains |
| `pos-v<version>` tags | POS app releases (separate product) | Not used by these workflows |

How "only main" is enforced, at three levels:
1. **The workflows refuse other branches.** "ERP release build", "ERP deploy" and "ERP rollback" stop
   at their first step unless they run on `main`.
2. **GitHub Environments:** each of `uat`, `kilimanjaro` and `group` has *Deployment branches* set to
   `main` (§7.3). A run from any other branch cannot read the deploy key.
3. **Builds come from main:** "ERP deploy" only fetches builds made from `main`.

Consequences:
- **A fix reaches a client** as fix branch → `develop` → `main` → new version (e.g. `1.13.1`) → UAT → client.
  There is no shortcut from a work branch to a server.
- **Testing unmerged work** happens locally or on the QA stack, not on these instances.
- **Workflow changes** (these `.github/workflows/erp-*.yml` files) take effect only once they are on
  `main`. GitHub runs manual workflows from the default branch.

## 1. How a release flows

1. Code reaches `main` the usual way: a PR into `develop`, then `develop` → `main`.
2. **Actions → "ERP release build" → Run workflow** (branch `main`) → version `1.13.0`.
   - Runs the backend unit and architecture tests and the web tests, then builds the jar and Angular.
   - Packages `orbixerp-1.13.0.tar.gz`, keeps it for 90 days, and tags the commit `erp-v1.13.0`.
   - A version can be built only once. Fix forward with a new version.
3. **Actions → "ERP deploy"** → version `1.13.0`, instance `uat` → Run.
4. Test on UAT. To rehearse on a client's current data first, see section 5.
5. **Actions → "ERP deploy"** → `1.13.0`, `kilimanjaro`. The job waits for approval: open the run,
   choose **Review deployments**, then **Approve**. Do the same for `group`.

Nothing ever deploys by itself. A merge to `main` does not touch the server.

### What a deploy does on the server (`orbix-deploy`)

1. Checks that the release is installed, there is at least 2 GB of free disk, and the database is reachable.
2. Backs up the database (`predeploy` backups are kept for 90 days). If the backup fails, the deploy stops and nothing changes.
3. Turns the "updating" page on. Pages show *"ORBIX ERP is being updated"*. The API answers
   `503` with the normal `{"data":null,"errors":[...]}` envelope, so POS tills treat it as a short
   outage.
4. Switches `/opt/orbix/<instance>/current` to the release and restarts `orbix@<instance>`. Flyway migrates at this point.
5. Waits up to 15 minutes for readiness. Then it turns the updating page off and checks the site the way a user sees it: the page must return 200 and the API without a login must return 401.
6. Prints `OK  uat: 1.12.0 -> 1.13.0 | schema V119 -> V121 | healthy in 52 s`.

**If the deploy fails:**
- **No migration ran:** it switches back to the previous release automatically. Nothing else changes.
- **A migration ran:** it stops, leaves the updating page on, and prints the exact `orbix-restore`
  command for the pre-deploy backup. Restoring is a human decision, made on the server (section 4).

## 2. Rollback

**Actions → "ERP rollback" → instance.** This switches back to the release that ran before the last
deploy. It only works if that deploy applied **no migration**; the server refuses otherwise. In that
case only a restore is safe (section 4).

## 3. Status

The **Server status** step at the end of every deploy shows one line per instance: release, service,
health, schema, last backup and memory. On the server, run `orbix-status`.

### From the Coolify panel (terminal only)

Coolify deploys Docker containers only. It cannot see or deploy the ERP, which runs as a jar under
systemd, so there is no deploy button for the ERP in Coolify. Its terminal, though, is a root shell on
the server: in **panel.orbixsystems.app**, open **Terminal** in the left menu and choose the
`localhost` server. (The terminal runs over `/terminal/ws` through nginx and has not yet been
tested on this server; if it does not connect, use SSH as in section 4.) From there you can run:

```bash
orbix-status                    # one line per instance
orbix-rollback uat              # same rules as the Actions rollback
orbix-deploy uat 1.13.0         # only a version already on the server (/opt/orbix/releases/)
```

Use it for checks and emergencies, not for routine deploys. It cannot build or test a version, it
skips the GitHub approval for client instances, and GitHub keeps no record of who ran it. Every run
is still written to `/var/log/orbix/deploy.log` on the server.

## 4. Restore (server only, on purpose)

```bash
ssh -i secrets/contabo-5.183.32.37/ssh/contabo-erp.pem root@5.183.32.37
ls /opt/orbix/uat/backups/
orbix-restore uat /opt/orbix/uat/backups/erp_uat_predeploy_20261221-020000.dump \
    --release 1.12.0 --confirm uat
```
The restore first saves the current database (`prerestore` backups are kept for 30 days). It then replaces the database, starts the given release and checks its health. `--confirm` must repeat the instance name.

## 5. Rehearse on a client's current data (UAT refresh)

```bash
orbix-refresh-uat kilimanjaro          # fresh copy of erp_kilimanjaro, taken now (read-only for kilimanjaro)
orbix-refresh-uat /path/to/backup.dump # or any pg_dump custom-format file
```
Only UAT's database is replaced; its settings, keys and release stay. Afterwards, UAT's logins are
the client's real logins. UAT cannot send email or SMS, and the client's tills and phones keep
pointing at their own instance.

## 6. Security model

- **The `deploy` key** is the SSH key GitHub holds. On the server it can only run
  `orbix-deploy-gate`, which accepts four commands: `upload <version> <sha256>`,
  `deploy <instance> <version>`, `rollback <instance>` and `status`. The key is set with
  `restrict` (no shell, no tty, no forwarding), the `deploy` user's password is locked, and sudo
  allows only those four scripts. **Restore is not reachable from GitHub.**
- **Uploads** go to `/opt/orbix/incoming`. `orbix-release-install` copies them where only root can
  write, then checks the sha256 and that the archive contains plain files and folders only, all
  under `<version>/`. Releases are immutable.
- **Environment secrets:** the SSH key and the server fingerprint are *environment* secrets.
  An environment that was never configured, and so has no approval rule, has no key, and its deploy stops
  at the first step.
- **Public repository:** Actions logs and build artifacts are visible to signed-in GitHub users.
  The server prints versions, timings and health only. Application logs from a failed deploy are
  saved on the server (`/var/log/orbix/`, root only) and never printed. Never put a secret in a
  release.
- **Secrets copies:** every secret (settings files, JWT keys, SSH keys) is kept in the owner's
  local `secrets/contabo-5.183.32.37/` folder, which is never committed.

## 7. One-time setup

### 7.1 Server toolkit
From a checkout, as an operator with the root key:
```bash
scp -r -i <root key> infra/contabo root@5.183.32.37:/root/contabo-toolkit
ssh -i <root key> root@5.183.32.37 'bash /root/contabo-toolkit/install.sh --deploy-pubkey /root/contabo-toolkit/deploy.pub'
```
`deploy.pub` is the public half of a new ed25519 key made only for GitHub:
`ssh-keygen -t ed25519 -N "" -C github-actions-deploy -f secrets/contabo-5.183.32.37/github-deploy/deploy_key`.
Re-running `install.sh` without `--deploy-pubkey` updates scripts and units only.

### 7.2 Bring the existing UAT under the toolkit
UAT was set up by hand on 2026-12-20. One command re-renders its nginx site from the template, which adds
the updating page; it keeps its settings, keys and database:
```bash
orbix-setup-instance uat --api-port 8083 --mgmt-port 9103 --nginx-only
```

### 7.3 GitHub (repository Settings)
1. **Environments → New environment:** `uat`, `kilimanjaro`, `group`.
   - `kilimanjaro` and `group`: tick **Required reviewers**, add the owner, and save.
   - All three: under **Deployment branches and tags**, choose *Selected branches* and add `main`.
   - In each environment, add **Environment secrets**:
     - `DEPLOY_SSH_KEY`: the *private* key `deploy_key`, the whole file.
     - `DEPLOY_KNOWN_HOSTS`: the server's host key line. Get it with
       `ssh-keyscan -t ed25519 5.183.32.37`, and check its fingerprint against
       `ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub` on the server.
2. **Secrets and variables → Actions → Variables:** add the repository variable `DEPLOY_HOST` = `5.183.32.37`.

## 8. Adding a client instance (moving Kilimanjaro or Group here)

To be planned per client. The order is:
1. Set up the instance. Keep the client's JWT keys so nobody is logged out:
   ```bash
   orbix-setup-instance kilimanjaro --api-port 8081 --mgmt-port 9101 --memory-max 2560M --xmx 2048m \
       --jwt-keys-from /root/kilimanjaro-keys
   ```
2. Copy `/etc/orbix/kilimanjaro.env` and the keys to the local secrets folder.
3. Rehearse: run `orbix-refresh-uat <client dump>`, then deploy the target release to UAT and check it.
4. Cut over in a quiet window:
   1. All tills sync and close their shifts.
   2. Take the final dump on the old server and copy it here.
   3. Run `orbix-restore kilimanjaro <dump> --release <version> --confirm kilimanjaro`.
   4. Repoint the POS tills and OrbixHQ to the new address.
   5. Keep the old server as a fallback.

## 9. Not done yet

- **Off-server copies of backups:** the owner will decide where. Until then, backups live only on this
  server.
- **Uptime alerts** per site, and an alert when a nightly backup is missing.
