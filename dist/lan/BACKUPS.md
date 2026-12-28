# OrbixERP LAN package - database backups

The service keeps all business data in PostgreSQL. `run\install.cmd` now schedules a
nightly dump of that database. Without a copy that leaves this machine, a dead disk
still loses everything - see "Copy them off the machine".

## What happens

| Item | Value |
|---|---|
| Scheduled task | `OrbixERP Backup`, daily at 01:30, runs as SYSTEM (same account as the service) |
| Script | `run\backup.cmd` -> `run\backup.ps1` (Windows PowerShell 5.1) |
| Output | `<install>\backups\orbixerp_<yyyyMMdd_HHmmss>.dump` (`pg_dump -Fc`, compress 9) |
| Log | `<install>\backups\backup.log` (never contains the password) |
| Retention | dumps older than 14 days are deleted; the newest 3 are always kept |
| Failure | exit code is non-zero and `backup.log` says why; task shows the code in Task Scheduler |

Re-running `run\install.cmd` refreshes the task (`schtasks /F`); `run\uninstall.cmd`
removes it and leaves existing dumps in place.

## Settings (all optional, in `resources\.env`)

The database host, port, name, user and password are read from `ERP_DB_URL`,
`ERP_DB_USER`, `ERP_DB_PASSWORD` - the same keys the service uses. Extra keys:

```
ERP_BACKUP_DIR=D:/OrbixBackups        # forward slashes; default <install>\backups
ERP_BACKUP_RETAIN_DAYS=14
ERP_BACKUP_KEEP_MIN=3
ERP_PG_DUMP_PATH=C:/Program Files/PostgreSQL/15/bin/pg_dump.exe
```

`pg_dump.exe` is looked up in this order: `ERP_PG_DUMP_PATH`, PATH, then the newest
`C:\Program Files\PostgreSQL\<n>\bin`. The client tools must be installed on this
machine (they are part of the normal PostgreSQL installer).

## Try it

```
run\backup.cmd -DryRun     shows what it would do, dumps and deletes nothing
run\backup.cmd             backup now (run as Administrator if the folder needs it)
schtasks /Run /TN "OrbixERP Backup"      run the scheduled task now
```

## Copy them off the machine

A backup on the same disk is not a backup. Point `ERP_BACKUP_DIR` at an external
drive, or at a folder synced by a cloud client (OneDrive, Google Drive, Dropbox) -
note SYSTEM must be able to write there - or copy `backups\` to another PC/drive
weekly. Keep at least one copy that is not in the building.

## Keep the secret key too

`run\install.cmd` adds `ERP_SECRETS_KEY` to `resources\.env`. It locks the email and SMS
account passwords stored in the database. Copy it once to a safe place that is not with
the backups. A backup restored on another machine needs the same key; without it only
those account passwords must be typed again, nothing else is lost.

## Restore (manual - there is no restore script on purpose)

Restoring REPLACES data. Do it with the service stopped and, if the current database
still exists, take a fresh dump first.

1. `run\stop.cmd`
2. Keep the current state: `run\backup.cmd`
3. Restore into the database, replacing its objects (use the PostgreSQL superuser or
   the database owner; you will be prompted for the password):

   ```
   "C:\Program Files\PostgreSQL\15\bin\pg_restore.exe" --host=localhost --port=5432 ^
       --username=erp --dbname=erp --clean --if-exists --no-owner ^
       "C:\OrbixERP\backups\orbixerp_20261222_013000.dump"
   ```

   To restore onto a new machine, first `createdb -U postgres -O erp erp`, then run the
   same command without `--clean --if-exists`.
4. `run\start.cmd`, then sign in and check recent documents.

Restore the dump into a database of the same or a newer PostgreSQL major version
than the one that produced it. The app runs Flyway on start, so restoring a dump
taken on an older release and then starting a newer jar upgrades it normally.
