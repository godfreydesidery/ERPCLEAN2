# Contabo server: releases and deploys (Docker images, Coolify, GitHub Actions)

How OrbixERP is released and deployed on the Contabo server `5.183.32.37`.

- Each instance is a **Coolify service** (panel → project *OrbixERP* → environment named after the
  instance) with two containers: **api** (the Spring Boot jar on Java 21) and **web** (the Angular
  files on nginx).
- **PostgreSQL 18 runs on the host**, not in Docker. The containers reach it as
  `host.docker.internal` (10.0.0.1).
- The **host nginx** is the front door: TLS, `/api` → api container, everything else → web
  container, and the "updating" page.
- **Releases** are two images on GitHub's registry, built and tested by GitHub Actions:
  `ghcr.io/godfreydesidery/orbixerp-api:<version>` and `…/orbixerp-web:<version>`.
- **Deploys** are started from GitHub Actions. The server takes the backup, switches the Coolify
  service to the new images, and checks the result.

Server toolkit: [`infra/contabo/`](../../infra/contabo/). How the server itself was built:
[contabo-server-setup.md](contabo-server-setup.md).

| Instance | Address | Ports on 127.0.0.1 (api / health / web) | Database | Status |
|---|---|---|---|---|
| `uat` | https://erp-uat.orbixsystems.app | 8083 / 9103 / 8183 | `erp_uat` | Running (Kilimanjaro copy) |
| `kilimanjaro` | https://erp-kilimanjaro.orbixsystems.app | 8081 / 9101 / 8181 | `erp_kilimanjaro` | Not set up yet |
| `group` | https://erp-group.orbixsystems.app | 8082 / 9102 / 8182 | `erp_group` | Not set up yet |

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
3. **Images come from main:** only "ERP release build" pushes images, and it runs on `main` only.

Consequences:
- **A fix reaches a client** as fix branch → `develop` → `main` → new version (e.g. `1.13.1`) → UAT → client.
  There is no shortcut from a work branch to a server.
- **Testing unmerged work** happens locally or on the QA stack, not on these instances.
- **Workflow changes** (these `.github/workflows/erp-*.yml` files) take effect only once they are on
  `main`. GitHub runs manual workflows from the default branch.

## 1. How a release flows

1. Code reaches `main` the usual way: a PR into `develop`, then `develop` → `main`. Before
   building, run the release build's checks on your own machine (see
   [Before you start a release build](#before-you-start-a-release-build) below).
2. **Actions → "ERP release build" → Run workflow** (branch `main`) → pick **patch**, **minor** or
   **major**. The workflow works out the number from the newest `erp-v` tag: from `1.13.2`, patch
   gives `1.13.3`, minor `1.14.0`, major `2.0.0`.
   - **patch** = fixes only. **minor** = new features, new screens, or a database migration.
     **major** = a big change clients must prepare for. A patch that adds a migration is refused
     with a message to run it again as minor; a patch with a `feat` pull request gets a warning.
   - The run's summary lists the pull requests in the release and any new migrations, so there is
     nothing to remember from the last release.
   - Typing an exact version in the second box still works (it must be newer than the newest
     release). Leave it blank otherwise.
   - Runs the backend unit and architecture tests and the web tests, then builds the jar and Angular.
   - Builds and pushes the two images `orbixerp-api:<version>` and `orbixerp-web:<version>`, and tags
     the commit `erp-v<version>`.
   - A finished version (its `erp-v` tag exists) cannot be built again. Fix forward with a new
     version. A build that failed before the tag can be run again: choose the same bump (the tag
     was never pushed, so the same number comes out) or type the version. A `main` commit that is
     already a release is refused - merge something new first.
3. **Actions → "ERP deploy"** → instance `uat`, version **blank** → Run. Blank on `uat` means the
   newest release.
4. Test on UAT. To rehearse on a client's current data first, see section 5.
5. **Actions → "ERP deploy"** → instance `kilimanjaro`, version **blank**. Blank on a client instance
   means **the version UAT is running now**, so what was tested is what goes out. The job waits for
   approval: open the run, choose **Review deployments**, then **Approve**. Do the same for `group`.
   - Type a version only to deploy something else, e.g. to go back to an older release.
   - The run's summary shows the change, e.g. `kilimanjaro: 1.13.2 -> 1.14.0`.

Nothing ever deploys by itself. A merge to `main` does not touch the server. The GitHub mobile app
can run and approve these workflows too.

### Before you start a release build

The release build runs the same checks as below. Running them locally first means a red test shows
up on your machine in minutes, not halfway through a release. Use a clean checkout of `main` at the
commit you are about to build:

```bash
git fetch origin && git switch main && git pull --ff-only
git status --short --untracked-files=no   # must print nothing (no changed tracked files)
```

| # | Where | Command | Same as the release build step |
|---|---|---|---|
| 1 | `backend/` | `mvn -B -ntp clean package` | "Backend - tests + jar" (unit + ArchUnit tests, then the jar) |
| 2 | `web/` | `npm ci` | "Web - install …" |
| 3 | `web/` | `npm test -- --watch=false` | "… unit tests …" |
| 4 | `web/` | `npm run build` | "… production build" |

All four must finish green. Then start "ERP release build". On GitHub these
steps took about 3 minutes for 1.13.0 (backend 1½, web 1¼); a first local run is slower while Maven
and npm fill their caches.

Also worth running for a release with database or backend changes (the release build does **not**
run these):
- `mvn -B clean verify` in `backend/`: the integration tests against a real PostgreSQL. Needs
  Docker. On Windows set `TESTCONTAINERS_RYUK_DISABLED=true` first.
- Boot the new version against a restored copy of a client's database, or deploy to UAT after a
  UAT refresh (section 5). A migration that passes on an empty test database can still fail on
  real data.

Windows notes:
- Run the web commands from a shell whose path starts with a capital `D:\`. A lowercase `d:\`
  current folder makes Vitest fail with "failed to find the runner".
- To narrow web tests while fixing one, use `npm test -- --watch=false --include=<path>`. A bare
  path runs zero tests.
- Locally the web tests run the full accessibility (axe) scan. CI skips the scan and only renders
  the screens, so a local run is the stricter of the two.

If the release build still fails on a test:
- **The test also fails locally:** fix it with a normal PR into `develop` and then `main`, and
  build again. The same version number can be reused, because the `erp-v` tag is only created
  after a build succeeds.
- **The test passes locally and on a rerun:** it is a flaky test. You may use **Re-run failed jobs**
  on the build to finish the release, but also log the test so it gets fixed. A flaky test is a
  real bug in the test, and the next one may block a client fix.

### What a deploy does on the server (`orbix-deploy`)

1. Checks: at least 2 GB of free disk, the database is reachable, and both images of the version
   can be fetched. A failed download is tried 3 times, and docker's own reason is printed each
   time. If any check fails, nothing changes.
2. Backs up the database (`predeploy` backups are kept for 90 days). If the backup fails, the deploy stops and nothing changes.
3. Turns the "updating" page on. Pages show *"ORBIX ERP is being updated"*. The API answers
   `503` with the normal `{"data":null,"errors":[...]}` envelope, so POS tills treat it as a short
   outage.
4. Sets the Coolify setting `ORBIX_VERSION` to the new version and asks Coolify to deploy: Coolify
   replaces the api and web containers. Flyway migrates when the new api container starts.
5. Waits for the new containers, then up to 15 minutes for readiness (it gives up early if the api
   container keeps crashing). Then it turns the updating page off and checks the site the way a
   user sees it: the page must return 200 and the API without a login must return 401.
6. Prints `OK  uat: 1.12.0 -> 1.13.0 | schema V119 -> V121 | live in 290 s`.

**If the deploy fails:**
- **No migration ran:** it goes back to the previous version automatically. Nothing else changes.
- **A migration ran:** it stops, leaves the updating page on, and prints the exact `orbix-restore`
  command for the pre-deploy backup. Restoring is a human decision, made on the server (section 4).
- **"could not download the images":** nothing changed. If the reason is about the server (network,
  unpacking a layer), run `docker pull` for both images on the server, then start the deploy again.
  If it says the version does not exist, run "ERP release build" for it first.
- The api container's log from the failed start is saved on the server (`/var/log/orbix/`, root
  only), never printed in GitHub.

How long it takes: about 3 minutes. 1.13.1 on UAT (2026-12-21) was live in 165 s, and the app
started in 117 s, so the updating page shows for about 2 minutes. A release whose migrations work on
a large database takes longer. Before 1.13.1 the api image used Alpine Java and a deploy took about
8½ minutes (app start 412 s); see [contabo-server-setup.md](contabo-server-setup.md) §14.

Tested on UAT on 2026-12-20: a version that was never built is refused before anything changes; a
deliberately broken version fails, and UAT goes back to the previous version on its own; a rollback
after a good deploy works.

## 2. Rollback

**Actions → "ERP rollback" → instance.** This goes back to the version that ran before the last
deploy. It only works if that deploy applied **no migration**; the server refuses otherwise. In that
case only a restore is safe (section 4).

Running a rollback a second time undoes the first one: the instance returns to the version it was
rolled back from, under the same no-migration check.

## 3. Status and the Coolify panel

The **Server status** step at the end of every deploy shows one line per instance: version,
containers, health, schema, last backup and memory. On the server, run `orbix-status`.

### What to use the Coolify panel for

Panel: **panel.orbixsystems.app → Projects → OrbixERP → `<instance>`** → the service of the same name.

| In the panel | Use it? |
|---|---|
| Status, **Logs** of the api and web containers, memory | Yes, any time |
| **Restart** | Yes: restarts the same version |
| **Stop** / **Start** | Yes, but users are cut off while it is stopped |
| **Environment Variables** (the instance's settings: database login, `JAVA_OPTS`, pool size, …) | Yes. A change takes effect on the next restart or deploy. Copy the change to the local secrets folder too |
| **Deploy / Redeploy** | Only to re-create the containers on the **same** version |
| Editing **`ORBIX_VERSION`** by hand, then Deploy | **No.** It skips the backup, the approval and the migration check. Change versions only with "ERP deploy" |
| Coolify's **Rollback** | **No.** It does not check migrations. Use "ERP rollback" |
| Editing the **compose file** | **No.** It is generated by `orbix-setup-instance` (ports, keys, limits); re-run that instead |

The panel's **Terminal** (left menu → choose `localhost`) is a root shell on the server, so the
`orbix-*` commands work there too (`orbix-status`, `orbix-rollback uat`, `orbix-deploy uat 1.13.0`).
Use it for checks and emergencies, not routine deploys: it skips the GitHub approval and GitHub
keeps no record. Every run is still written to `/var/log/orbix/deploy.log`. (The terminal runs over
`/terminal/ws` through nginx and has not been tested on this server yet; if it does not connect,
use SSH as in section 4.)

Coolify cannot start a GitHub Actions run; deploys always start in GitHub.

## 4. Restore (server only, on purpose)

```bash
ssh -i secrets/contabo-5.183.32.37/ssh/contabo-erp.pem root@5.183.32.37
ls /opt/orbix/uat/backups/
orbix-restore uat /opt/orbix/uat/backups/erp_uat_predeploy_20261221-020000.dump \
    --release 1.12.0 --confirm uat
```
The restore first saves the current database (`prerestore` backups are kept for 30 days). It then
stops the containers, replaces the database, starts the given version (or the current one, without
`--release`) and checks its health. `--confirm` must repeat the instance name.

## 5. Rehearse on a client's current data (UAT refresh)

```bash
orbix-refresh-uat kilimanjaro          # fresh copy of erp_kilimanjaro, taken now (read-only for kilimanjaro)
orbix-refresh-uat /path/to/backup.dump # or any pg_dump custom-format file
```
Only UAT's database is replaced; its settings, keys and version stay. Afterwards, UAT's logins are
the client's real logins. UAT cannot send email or SMS, and the client's tills and phones keep
pointing at their own instance.

## 6. Security model

- **The `deploy` key** is the SSH key GitHub holds. On the server it can only run
  `orbix-deploy-gate`, which accepts three commands: `deploy <instance> <version>`,
  `rollback <instance>` and `status`. The key is set with `restrict` (no shell, no tty, no
  forwarding), the `deploy` user's password is locked, and sudo allows only those three scripts.
  **Restore is not reachable from GitHub.** GitHub sends no files to the server; the server pulls
  the images itself.
- **Coolify API:** the deploy scripts drive Coolify through its API on `127.0.0.1:8000` with a token
  stored only on the server (`/etc/orbix/coolify-api.token`, root only). The token can read, change
  and deploy, but cannot delete anything or read secret values. The public nginx refuses
  `/api/v1/` on the panel address, so the API cannot be used from the internet.
- **Containers:** the api container runs as the `orbix` user (not root), with a memory limit. All
  container ports are bound to `127.0.0.1`; only the host nginx is reachable from outside.
- **Database:** PostgreSQL listens on localhost and on Docker's host address (10.0.0.1, not reachable
  from the internet). Containers may only open the database named like their role
  (`erp_uat` → `erp_uat`).
- **Environment secrets:** the SSH key and the server fingerprint are *environment* secrets.
  An environment that was never configured, and so has no approval rule, has no key, and its deploy stops
  at the first step.
- **Public repository and public images:** Actions logs and the images can be seen by anyone. They
  hold only what the public source holds. Settings and secrets are Coolify settings on the server,
  never in an image. The server prints versions, timings and health only.
- **Secrets copies:** every secret (Coolify settings, JWT keys, SSH keys, the Coolify API token) is
  kept in the owner's local `secrets/contabo-5.183.32.37/` folder, which is never committed.

## 7. One-time setup

### 7.1 Server toolkit
From a checkout, as an operator with the root key:
```bash
scp -r -i <root key> infra/contabo root@5.183.32.37:/root/contabo-toolkit
ssh -i <root key> root@5.183.32.37 'bash /root/contabo-toolkit/install.sh --deploy-pubkey /root/contabo-toolkit/deploy.pub'
```
`deploy.pub` is the public half of a new ed25519 key made only for GitHub:
`ssh-keygen -t ed25519 -N "" -C github-actions-deploy -f secrets/contabo-5.183.32.37/github-deploy/deploy_key`.
Re-running `install.sh` without `--deploy-pubkey` updates scripts and templates only.
The toolkit needs Coolify's API token and ids in `/etc/orbix/` first: see
[contabo-server-setup.md](contabo-server-setup.md) §5.

### 7.2 Set up an instance
```bash
orbix-setup-instance uat --api-port 8083 --mgmt-port 9103 --web-port 8183 --memory 1800m --xmx 1024m
```
This creates the database and role, the JWT keys, the Coolify service with its settings, the
nginx site and certificate, and the nightly backup timer. It does not start anything; the first
"ERP deploy" does. UAT was moved to containers this way on 2026-12-20, importing its existing
settings with `--settings-from /etc/orbix/uat.env`. That file was removed on 2026-12-21, so the
settings now live only in Coolify (and the owner's local secrets copy).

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
3. **Packages (after the first "ERP release build"):** the build creates the packages
   `orbixerp-api` and `orbixerp-web` on ghcr.io. For each, open your GitHub profile → **Packages** →
   the package → **Package settings** and check:
   - **Visibility: Public** (*Change visibility* if not). "ERP deploy" checks this.
   - **Manage Actions access:** the repository `ERPCLEAN2` is listed with **Write**. Without it,
     "ERP release build" is refused when it pushes ("denied"). On 2026-12-20 the first 1.13.0 build
     pushed `orbixerp-api` but was refused on `orbixerp-web` this way.
   A build that fails before the `erp-v<version>` tag is pushed is not a release: fix the cause and
   run "ERP release build" again with the same version. Only a version with its `erp-v` tag can
   be deployed.

## 8. Adding a client instance (moving Kilimanjaro or Group here)

To be planned per client. The order is:
1. Set up the instance. Keep the client's JWT keys so nobody is logged out:
   ```bash
   orbix-setup-instance kilimanjaro --api-port 8081 --mgmt-port 9101 --web-port 8181 \
       --memory 2560m --xmx 2048m --jwt-keys-from /root/kilimanjaro-keys
   ```
2. Copy the keys and, after the first deploy, the service's settings file
   (`/data/coolify/services/<uuid>/.env`) to the local secrets folder.
3. Rehearse: run `orbix-refresh-uat <client dump>`, then deploy the target version to UAT and check it.
4. Cut over in a quiet window:
   1. All tills sync and close their shifts.
   2. Take the final dump on the old server and copy it here.
   3. Run `orbix-restore kilimanjaro <dump> --release <version> --confirm kilimanjaro`.
   4. Repoint the POS tills and OrbixHQ to the new address.
   5. Keep the old server as a fallback.

## 9. Not done yet

- **Off-server backups:** the scripts are ready but nothing is uploaded until `orbix-offsite setup`
  is run (last section). Until then the nightly backup timer keeps 14 days on this server only.
- **Uptime alerts** per site, and an alert when a nightly backup is missing.

## Off-server backup copies (Backblaze B2)

Each nightly backup is also uploaded, encrypted, to a private Backblaze B2 bucket. File names are
encrypted too. Pre-deploy and manual backups stay on the server only.

**Set up once**
1. In Backblaze: create a **private** bucket, and an application key limited to that bucket that can
   list, read and write files but **not delete** them. A stolen server then cannot erase the copies.
2. On the bucket, add a lifecycle rule that removes old copies, for example after 30 days. The server
   never deletes anything there.
3. On the server: `apt-get install rclone`, update the toolkit with `install.sh`, then run
   `orbix-offsite setup` and type the key and bucket name when asked.
4. **Copy `/etc/orbix/offsite.rclone` to the secrets folder.** It holds the encryption passwords.
   Without it no copy can ever be read.
5. Run `orbix-backup <instance>` and check it with `orbix-offsite list <instance>`.

**Get a backup back:** `orbix-offsite fetch <instance> <file> <folder>` downloads it, decrypts it and
checks that it is readable. On another computer: install rclone, then
`rclone --config offsite.rclone copy orbix-offsite:<instance>/<file> .`

**Check it:** `orbix-status` shows the last upload in the OFF-SERVER column. After a failed upload the
backup is still on the server, and the next night uploads everything that is missing. There is no
alert yet, so look at this column regularly.

**Change the key:** create a new one in Backblaze, replace only `account` and `key` in
`/etc/orbix/offsite.rclone`, copy the file to the secrets folder, then delete the old key. Never
change `password` or `password2`: older copies would become unreadable.
