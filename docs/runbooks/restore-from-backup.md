# Restoring from a backup

Rehearsed 2026-08-30 against a real dump of a real database — 19 exams, 176
attempts, 34 candidates, 8 classes — and the numbers below are what that run
produced. The README told anyone reading it to practise this once before they
needed it; this is that practice, written down so the next person does not have
to discover the steps under pressure.

## What the backup is

Both production stacks — `compose.prod.yaml` and `compose.tailscale.yaml` — run the
same `backup` service, and the deployment that actually runs is the tailnet one
(`deploy-tailscale.md`). **Substitute the compose file you are running for every
`-f infra/compose/compose.prod.yaml` below**; the project name is `ielts` either way,
so a command aimed at the wrong file will report no such service rather than act on
the wrong stack.

Every `docker compose` command against either file needs `--env-file
infra/compose/.env.prod`, including read-only ones like `ps`. The `${VAR:?}` guards
are evaluated before compose decides what you asked for, so without it even `ps`
fails with `required variable POSTGRES_PASSWORD is missing a value` rather than
listing anything. That is the guard working, not a broken command.

The service writes `pg_dump --clean --if-exists | gzip` into `IELTS_BACKUP_ROOT`
every `BACKUP_INTERVAL_SECONDS` (default a day), keeping the last `BACKUP_KEEP`
(default 14). It writes to `<name>.partial` and renames on success, so a dump
interrupted half way through is never mistaken later for a usable backup.

`IELTS_BACKUP_ROOT` is unset in the current deployment, so the dumps are at the
default — `infra/compose/backups/`, beside the compose file, written by root from
inside the container. That directory is gitignored, and it needs to stay that way:
a dump is plain SQL holding every exam and every result, which makes it both the
thing worth protecting and the one file that must never reach a remote.

One file is the whole database: every schema, every module's Flyway history, and
the row that says which migration each module has reached.

## Rehearse it, do not trust it

A backup nobody has restored is a file, not a backup. Restore into a throwaway
database rather than over the live one — it answers the same question and
answers it safely.

```bash
# 1. A scratch PostgreSQL, on the same major version as production.
docker run -d --name restore-drill \
  -e POSTGRES_USER=ielts -e POSTGRES_PASSWORD=drill -e POSTGRES_DB=ielts_db \
  postgres:17-alpine

# 2. Load the dump. ON_ERROR_STOP=0 so one bad statement does not hide the rest;
#    what matters is the count of errors, and it should be zero.
zcat infra/compose/backups/ielts-<timestamp>.sql.gz \
  | docker exec -i restore-drill psql -U ielts -d ielts_db -v ON_ERROR_STOP=0 \
  > restore.log 2>&1
grep -c '^ERROR' restore.log        # expected: 0

# 3. Is the content there?
docker exec restore-drill psql -U ielts -d ielts_db -tAc \
  "select (select count(*) from catalog.exams) || ' exams, '
       || (select count(*) from attempt.attempts) || ' attempts, '
       || (select count(*) from candidate.candidates) || ' candidates, '
       || (select count(*) from classroom.classes) || ' classes'"

# 4. Did the schema history come with it? A restore that loses this makes the
#    next start try to re-run every migration.
docker exec restore-drill psql -U ielts -d ielts_db -tAc \
  "select count(*) || ' migrations, all successful: ' || bool_and(success)
     from flyway_schema_history"

# 5. The question the other four are proxies for: does the application serve
#    from it? Start the API against the scratch database.
docker run -d --name restore-api --network container:restore-drill \
  -e IELTS_DB_URL=jdbc:postgresql://localhost:5432/ielts_db \
  -e IELTS_DB_USER=ielts -e IELTS_DB_PASSWORD=drill -e IELTS_PORT=8080 \
  -e ADMIN_JWT_SECRET_KEY=restore-drill-admin-secret-key-32-characters \
  -e CANDIDATE_JWT_SECRET_KEY=restore-drill-candidate-secret-key-32-chars \
  ielts-api          # the image the `ielts` project built; `ielts-fullstack-api` for the dev stack
docker logs restore-api 2>&1 | grep -E 'up to date|Started IeltsApiApplication'

docker rm -f restore-api restore-drill
```

What the 2026-08-30 rehearsal produced: zero errors, identical counts on both
sides, 17 migrations recorded and all successful, and the API logging
`Schema "public" is up to date. No migration necessary.` before starting. That
last line is the one to look for — it means the restore brought the schema
history with it and the application will not try to migrate a database that is
already migrated.

## Restoring for real

Same command without the scratch container. It replaces the live database,
because the dump carries `--clean --if-exists`:

```bash
COMPOSE="-f infra/compose/compose.tailscale.yaml --env-file infra/compose/.env.prod -p ielts"
# ...or compose.prod.yaml. The --env-file is not optional; see above.

docker compose $COMPOSE stop api
zcat infra/compose/backups/ielts-<timestamp>.sql.gz \
  | docker compose $COMPOSE exec -T postgres \
      psql -U ielts -d ielts_db
docker compose $COMPOSE start api
```

Stop the API first. A restore that runs while the application is writing leaves
a database that is neither the backup nor what was there before.

## What a restore does not bring back

- **Media.** Listening audio and figures live on a bind-mounted directory, not
  in the database. `IELTS_MEDIA_ROOT` needs its own backup, and without it every
  restored Listening test is silent and every figure is missing.
- **Redis.** Answers buffered but not yet flushed are lost. That is bounded by
  the flush interval and is the trade the write-behind buffer makes on purpose.
- **Sessions.** The signing keys are in `.env.prod`, not the database, so tokens
  survive a restore — but if the keys were lost with the machine, everyone signs
  in again.
