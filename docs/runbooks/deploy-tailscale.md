# Deploying on a Tailscale tailnet

This is the deployment that is actually running. It exists instead of the public
domain stack because of a constraint that is not technical: the Cambridge
material in the catalogue stands on personal, non-commercial use on a private
deployment (`docs/content-attribution.md`), and the platform does not enforce
that on its own.

## Why the tailnet is load-bearing

`SecurityConfig` leaves every path `permitAll()` at the filter-chain level and
lets each endpoint declare its own rule with `@PreAuthorize`. `CatalogController`
declares none, by design - a candidate has to be able to read an exam. So on any
publicly reachable URL, `GET /api/catalog/exams` and
`GET /api/catalog/exams/{examId}/versions/{versionId}` hand the passages and the
question text to anyone, signed in or not, and `location /media/` serves the
recordings as static files with no authentication at all. Answer keys are the
one thing that stays server-side, in `AnswerKeyJson`.

None of that is a bug. It is what a practice platform has to do. It does mean
the perimeter, not the application, is what keeps this deployment private, and
the tailnet is that perimeter.

## What runs

`infra/compose/compose.tailscale.yaml`, project name `ielts`. Same images and
same secrets as `compose.prod.yaml`, minus Caddy, and with exactly one port
published - `127.0.0.1:8095` - which is not reachable from another machine.
`tailscale serve` on the host terminates TLS with a tailnet certificate and
forwards to it.

    docker compose -f infra/compose/compose.tailscale.yaml \
      --env-file infra/compose/.env.prod -p ielts up -d --build
    sudo tailscale serve --bg 8095

Check what is served with `tailscale serve status`, and take it down with
`sudo tailscale serve --https=443 off`.

## First-time setup

1. `curl -fsSL https://tailscale.com/install.sh | sh`
2. `sudo tailscale up --hostname=ielts` and follow the printed URL.
3. Fill `IELTS_MEDIA_ROOT` and `ADMIN_SEED_EMAIL` in `infra/compose/.env.prod`.
   `IELTS_DOMAIN` and `IELTS_TLS_EMAIL` are read only by `compose.prod.yaml`
   and are ignored here.
4. Bring the stack up, then `sudo tailscale serve --bg 8095`.
5. Add whoever needs access from the Tailscale admin console. They reach the
   site only after joining the tailnet - there is no second gate.

## Content came from the development stack

The production database starts empty: `IELTS_CATALOG_SEED_ENABLED` is `false`,
so nothing is seeded. The catalogue was carried over from the `ielts-fullstack`
development stack, schema `catalog` only:

    docker exec ielts-fullstack-postgres-1 \
      pg_dump -U ielts -d ielts_db -n catalog --clean --if-exists > catalog.sql
    docker exec -i ielts-postgres-1 \
      psql -U ielts -d ielts_db -v ON_ERROR_STOP=1 < catalog.sql

Only `catalog`. The development database also holds forty test candidates and
nearly two hundred attempts from smoke runs, plus administrator accounts seeded
with the password that `compose.yaml` puts in git. None of that belongs in a
deployment people actually use, and a whole-database restore would have brought
all of it, silently replacing the generated administrator with a public one.

Check the two databases agree before restoring - `flyway_schema_history` must
match on both, or the dumped tables will not fit the schema Flyway built:

    docker exec <container> psql -U ielts -d ielts_db \
      -tAc "select version from flyway_schema_history order by version;"

## Media is not in the database and not in the dump

Recordings and figures live in `IELTS_MEDIA_ROOT` on the host - currently
`/home/hihi/ielts-content/media`, about 327 MB - bind-mounted read-only into the
web container and read-write into the API. A database backup does not contain
them. Backing up the database alone would restore a catalogue whose every audio
reference is a 404.

## Backups

The `backup` service dumps the database on start and every
`BACKUP_INTERVAL_SECONDS` after, keeping `BACKUP_KEEP`, into
`infra/compose/backups/`. That directory is gitignored: a dump is plain SQL
holding every exam and every result.

The dumps sit on the same disk as the volume they protect, which covers a bad
migration or a dropped table and does not cover the disk failing. Copy them off
the machine periodically. Restoring is `docs/runbooks/restore-from-backup.md`.

## Moving to a public domain later

`compose.prod.yaml` is untouched and still the way to do it. Buy a domain, put
it on Cloudflare, set `IELTS_DOMAIN` and `IELTS_TLS_EMAIL`, and bring that file
up instead. Before doing so, settle the question `content-attribution.md`
raises: a public site is the case the recorded position explicitly does not
cover. Cloudflare Access in front of the tunnel keeps the perimeter that the
tailnet provides here, without the tailnet's user limit.
