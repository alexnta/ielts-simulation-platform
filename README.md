# IELTS Simulation Platform

A computer-delivered IELTS practice platform: Listening, Reading and Writing, taken one skill
at a time or as a full three-section sitting, with a server-authoritative timer, autosave, and
objective grading. Writing is marked by a teacher.

Independent practice software. Not affiliated with or endorsed by IELTS test partners. Scores
are practice estimates and are never official IELTS scores.

## Stack

- **Backend** — Spring Boot 4.1 on Java 25, a Maven multi-module build: one API host and seven
  bounded modules (Catalog, Attempt, Scoring, Report, Admin, Candidate, Classroom) that never
  reference each other directly — only typed contracts in `buildingblocks/contracts`. One
  PostgreSQL database with a schema per module, Flyway owning the schema, and Redis for
  write-behind autosave buffering.
- **Frontend** — React 19, TypeScript, Vite, Tailwind. A candidate SPA plus an admin console.

The backend was ported from ASP.NET Core, which is why a few things are written the way they
are; `docs/dotnet-compatibility.md` explains which and why.

See `.agent/architecture.md` for module boundaries and `.agent/constraints.md` for the rules
that changes must respect.

## Run the whole stack

```bash
docker compose -f infra/compose/compose.yaml -p ielts-fullstack up -d --build
```

| Service | URL | Notes |
|---|---|---|
| Candidate SPA | http://localhost:8090 | nginx also proxies `/api` to the API |
| API | http://localhost:8091 | Flyway migrates and the practice exam seeds on startup |
| PostgreSQL, Redis | internal only | not published to the host |

Admin console: http://localhost:8090/admin. There is deliberately no link to it from the
candidate site. Seed credentials come from `ADMIN_SEED_EMAIL` / `ADMIN_SEED_PASSWORD`.

Stop with `down`. **Do not add `-v`** unless you mean to erase the database, including every
imported exam.

## Exam media (audio and figures)

Listening audio and question figures are **not stored in git** — the recordings alone run to
hundreds of megabytes. They are served from a directory bind-mounted into the web container, so
adding a recording needs no image rebuild.

`compose.yaml` defaults to the repo-relative `infra/media`, which ships empty. Point
`IELTS_MEDIA_ROOT` at wherever the files actually live:

```bash
# infra/compose/.env   (gitignored)
IELTS_MEDIA_ROOT=/absolute/path/to/media
```

**Without this, the stack starts and Listening tests open, but every recording is silent and
every figure is missing.** That is the most likely surprise on a fresh clone.

The directory is served at `/media/`, so a file at `<root>/cam16/t1p1.mp3` is referenced from
exam content as `/media/cam16/t1p1.mp3`:

```
media/
├── cam16/
│   ├── t1p1.mp3 … t4p4.mp3      # one file per Listening part
│   └── t1-map-stevenson.png     # figure for a map-labelling group
└── listening-practice-1.mp3
```

MP3, M4A/AAC and PNG all work; nginx serves byte ranges, so seeking works.

## Authoring exams

Sign in to `/admin` and either upload a source JSON file or build an exam by hand. An import
lands as a **Draft**: check the answer keys, then publish to release it to candidates. Only a
Draft can be deleted; a published version is immutable because attempts reference it.

Correcting something already published means importing a **new version**. Re-import the corrected
file under the same exam code: it lands as a Draft version 2 and the published version stays
untouched until you publish the new one in its place. Candidates always sit the latest published
version. Re-importing an unchanged file is reported as a duplicate rather than stacking versions
that say the same thing.

### What the marker already accepts

Answer keys hold the answer, not every way of writing it. Marking ignores case and
spacing, and treats these as the same answer, so they do **not** need listing:

- a leading **the / a / an** — what the brackets in a printed Cambridge key mean
- a **hyphen** written as a space or run together: `orang-utan`, `orang utan`, `orangutan`
- a **curly apostrophe**, which is what most keyboards produce
- a **trailing full stop**
- the **American spelling** of a British one, from a fixed list — `harbour/harbor`,
  `centre/center`, `organisation/organization`, `travelled/traveled` and about sixty more

Everything else still has to be listed, separated by `;`: a synonym, a different word
order, a number written out. And these deliberately stay **wrong**, because they are wrong
in the real test — a spelling mistake, a singular where the key is plural, extra words.

The rules are versioned (`AnswerEquivalence.VERSION`) and the reasoning, including what
was deliberately left out, is in `.agent/architecture.md`.

A source carries either a top-level `passages` array (Reading only) or a `sections` array:

```jsonc
{
  "id": "MY-TEST-01",
  "title": "Academic Practice Test",
  "test_type": "Academic",
  "sections": [
    { "type": "Listening", "duration_seconds": 1800, "parts": [
      { "id": "p1", "part_number": 1, "title": "Part 1",
        "audio": { "url": "/media/cam16/t1p1.mp3" },
        "question_groups": [ /* … */ ] } ] },
    { "type": "Reading", "duration_seconds": 3600, "passages": [ /* … */ ] },
    { "type": "Writing", "duration_seconds": 3600, "tasks": [
      { "task": 1, "minimum_words": 150, "prompt": "…",
        "image": { "url": "/media/chart.png", "alt": "Bar chart of …" } } ] }
  ]
}
```

Question types: `true-false-not-given`, `yes-no-not-given`, `multiple-choice`,
`multiple-select`, `short-answer`, `summary-completion`, `table-completion`,
`matching-headings`, `matching-information`, `matching-sentence-endings`.

Notes that catch people out:

- An `image` needs both `url` and `alt`; publication rejects a figure without a description.
- A figure on a question group overrides one inherited from its part, so a map shows only above
  the questions it belongs to.
- For `multiple-select`, `accepted_answers` is the one correct combination (`["C", "D"]`), and
  its length sets how many options the candidate may tick.
- A `summary-completion` group needs one question whose text holds the template with
  `{{gap1}}`, `{{gap2}}` … markers, and every answer must match a word-bank entry exactly.
- Question numbers must be unique across the exam; the candidate palette numbers them in order.

Answer keys live in a server-only `answer_key_json` column. They never appear in a candidate
snapshot, a score report or the post-submission review, which shows only whether each answer
was right.

## Renaming an exam

The candidate library is ordered by exam code, so a paper named badly once was
ordered badly for ever — the four-question seeded demo sat above every real
paper on every tab because "A" comes before "C". **Rename** on the exam list
moves both the code and the name. Administrators only, and versions are not
touched: what was published stays published, byte for byte, with the same
content hash.

The code is not decoration. A re-import matches an exam by it, so a paper moved
to a code its source file no longer names will import again as a *new* exam
rather than as a new version of the old one. That is the whole risk, and it is
why the rename is an Admin action rather than an Editor one.

## The score is its own page

A finished paper sends the candidate to `/results/{attemptId}`, away from the exam shell. The
score used to be appended under the paper the candidate had just sat, so they read their band
with the countdown still above it and the passage — or the audio player — still below: the test
looked like it was running while its own result was on screen. Reviewing your answers happens on
that page too, and reopening a finished attempt goes straight there rather than back into the
workspace.

Giving it a URL also makes a result something to return to: `Your tests` links to it, and it
survives a refresh. A full test keeps the exam shell until its last section is finished, because
the session still has to be advanced; the result page comes after that.

## Candidate accounts

An account is optional. Anyone can sit a test without one and it works exactly as before; an
account only means the attempt is kept, so the candidate can come back to `Your tests` and open
the result again.

Every call that touches an attempt carries the candidate's token when there is one — start,
resume, autosave, submit, the report and the PDF alike. That is not decoration: an attempt
somebody signed in for belongs to them, and the server answers not-found to anyone else, so a
call that forgets the token gets a 404 for the candidate's own paper.

### Resetting a forgotten password

Set `PASSWORD_RESET_ENABLED=true` along with `SMTP_HOST`, `PASSWORD_RESET_SITE_URL` and
`PASSWORD_RESET_FROM`, and a "Forgot your password?" link appears under the sign-in form. With any
of them missing the feature is off: the SPA is told and draws no link, and the endpoint does
nothing. That is deliberate — a reset flow that cannot send the email is worse than none, because
it tells a candidate to check an inbox that will stay empty.

Asking for a link **always** answers the same way, whatever address is given. Saying "no such
account" would turn the endpoint into a way to find out which addresses are registered, which is
the usual mistake in a forgotten-password flow; the SPA repeats the same wording for the same
reason.

The token is 32 random bytes, emailed once and stored only as a SHA-256 hash — the table is a list
of ways into accounts, so reading it must not be enough to use it. It works once, expires in an
hour, and asking again retires any earlier link, so a message sent to an address the candidate has
since lost cannot still be used. Completing a reset bumps the account's token version, which signs
out every device: if somebody else knew the old password, that is the point.

Most providers need an app password in `SMTP_PASSWORD` rather than the account password.

### Signing in with Google

Set `GOOGLE_OAUTH_CLIENT_ID` and a "Continue with Google" button appears next to the password
form. Leave it empty and Google sign-in is simply off: the SPA is told so and draws nothing, and
the endpoint refuses every token — without a client id there is no audience to check one against,
and a token Google issued for some other site would otherwise be perfectly valid here.

To get the id: Google Cloud Console → APIs & Services → Credentials → Create credentials →
OAuth client ID → **Web application**, then add your origin (`http://localhost:8090`, and your
real domain in production) under *Authorised JavaScript origins*. There is no client secret in
this flow; the browser gets an id token and the server verifies it. What the server checks, in
order: the signature against Google's published keys, that the audience is this client id, that
the issuer is Google, that it has not expired, and that the email is verified.

An account is matched on Google's `sub` claim first and the verified email only as a fallback —
that fallback is what links an account somebody first made with a password to the Google identity
for the same address. The other order would be wrong: an email can be given up and reassigned at
the provider, and matching on it alone would hand the new holder the old account. An account made
through Google has no password at all, and password sign-in for it fails on the same branch as a
wrong password.

Turning it on widens the SPA's Content-Security-Policy, because Google's button is drawn by a
script from `accounts.google.com` inside a frame from the same origin. That is in `nginx.conf`
and applies whether or not a client id is set; with none set, nothing is ever loaded from there.

Accounts live in their own `candidate` schema with their own signing key and their own token
audience, separate from the staff accounts in `admin`. A candidate token opens nothing in the
console and a staff token is not a candidate — both directions are covered by tests. Set
`CANDIDATE_JWT_SECRET_KEY` (at least 32 characters) or candidate sign-in cannot issue a token.

## When the time runs out

Running out of time is how most people finish a section, so it ends the test the same way
pressing Submit does. At zero the screen stops taking answers and says the paper is being
submitted; a few seconds later the result appears.

The server is what actually ends it, not the browser. Every answer it accepted before the
deadline is frozen into the same immutable submission a Submit produces, stamped at the deadline,
and sent for marking — so a candidate who closed the laptop, lost the network, or simply walked
away still gets their paper marked. The attempt is recorded as `Expired` rather than `Submitted`,
because they did not submit it, but it is graded and reviewable either way.

The countdown itself is measured against the server's clock, not the browser's: the SPA asks
`GET /api/time`, keeps the difference, and re-checks it on a schedule and every time the tab or
the connection comes back. A machine with a wrong clock shows the right amount of time left.

## Speaking

Speaking is practice, not an examination. Nothing is recorded and nothing is marked — that stays
out of scope — so what a section holds is the prompts an examiner would put and the clock they
would put them against, which is the part that is hard to rehearse alone.

A set has the three stages. Parts 1 and 3 are lists of questions. Part 2 is the cue card, with a
minute to prepare that rolls straight into two minutes to talk, because that is how the real turn
goes; the clock reads from elapsed wall-clock time rather than counted ticks, so a backgrounded
tab does not quietly gain the candidate extra seconds.

A prompt is a question with no accepted answers, and that absence is the whole mechanism: the
grader already treats a key-less question as pending-manual and leaves it out of the objective
count, and only an Essay is ever queued for marking. Nothing downstream needed a special case.
Publication validation exempts `SpeakingPrompt` alongside `Essay` — every other type must still
carry a key, because publishing one without marks a right answer wrong.

Sets are imported like any other exam. `~/ielts-content/exams/build_speaking_cam20.py` builds them
from OCR'd prompt pages; OCR being what it is, check the wording in **Edit content** afterwards.

## Editing an exam, and uploading its media

A draft can be opened and edited: **Edit content** on the exam list, or from the
answer-key screen. The form is the same one that creates an exam, loaded with what
the draft was built from.

That is possible because the source file is now kept on the version
(`exam_versions.source_json`). It could not be reconstructed otherwise — the ids in
a source are hashed into the stored UUIDs by `DeterministicId`, and a hash has no
inverse. Versions imported before this column existed say so and can only be
replaced by uploading a file.

Saving replaces the draft **in place**: same version id, same version number, so any
part of the source that did not change keeps the ids it had. Changing the source's
own `id` is refused, because the version id is derived from it and rebuilding would
quietly abandon the draft rather than edit it. A published version is never editable.

Audio and figures upload from the same form. `POST /api/admin/media` writes into the
directory the web tier serves `/media/` from — read-write for the API, read-only for
nginx, so nothing that can reach the static server can add to it. The stored name is
derived from the upload and never taken from it, which is both the path-traversal
defence and what stops two editors' `part1.mp3` overwriting each other.

**The media directory must be writable by the API's user.** In Docker the API runs as
uid 10001 while a mounted host directory belongs to whoever created it, so uploads
fail with a permission error until you fix that:

```bash
chmod -R a+rwX "$IELTS_MEDIA_ROOT"      # or: chown -R 10001:10001 "$IELTS_MEDIA_ROOT"
```

The limit is 32 MB, enforced in three places that have to agree: nginx's
`client_max_body_size`, Spring's multipart limit, and the service itself. nginx
defaults to 1 MB, which refuses every Listening recording with an HTML error page the
console cannot parse — that is why it is set explicitly.

## Classes

A teacher opens a class, reads its six-character code out, and the students who
type it in are shown the papers set for them — above the public library, not
instead of it. Sitting a test without an account still works exactly as before;
a class is a list of people, so it needs somebody to be on it.

Staff accounts now come in three roles. **Teacher** runs classes and marks the
essays of their own students; **Editor** prepares content; **Admin** does both
and manages accounts. Teacher is a third role rather than a rename of Admin,
because somebody still has to create these accounts and publish the material
shared between classes.

`/admin/classes` is the teacher's screen: the join code with a button to issue a
new one, the papers set for the class, and a register of who has sat what with
the band they got. A paper is *assigned* to a class, never owned by it, so the
same Cambridge paper can be set for five classes without being copied and
`catalog.exam_versions` is never touched — attempts reference versions, and a
version editable to suit one class would move ground under a paper somebody has
already sat.

What a teacher may see is the part worth knowing about. Before classes existed,
staff meant staff: any Admin or Editor could read any attempt in the deployment.
That is still true of those two roles. A teacher is trusted with their own
students only, so their report access, their marking queue, and every class
screen ask Classroom whether the student is in one of their classes, and answer
not-found rather than forbidden when the answer is no — a teacher cannot tell an
id that is wrong from one that belongs to another class. A teacher with no
students has an empty queue, which is the answer and not a reason to fall back to
showing them everyone's.

Issuing a new join code closes the old door and leaves the room as it was:
students already in stay in. Archiving a class stops new joins and keeps every
result.

## Writing marking

Submitted essays queue at `/admin/marking`. A marker records either the four IELTS criteria —
the overall band is their average rounded to the nearest half band — or a single overall band,
plus feedback. The candidate sees "waiting to be marked" until **every** task of their attempt
is marked; Task 2 then counts double towards the Writing band.

The queue is a list of sittings, not of essays, and each one is labelled with the candidate who
sat it and the exam it came from. That grouping is the point: Task 2 is worth double and no band
is shown until both are done, so marking them as unrelated rows meant giving Task 2 a band
without knowing what Task 1 had just been given. Filtering by status matches individual tasks
and then widens to the whole sitting, so a half-marked attempt stays under "awaiting marking"
*carrying the band its first task already holds*. A sitting nobody signed in for shows no name,
which is a walk-in rather than missing data.

`GET /api/admin/marking/writing` also takes `examId` to narrow to one exam and `q` to search
candidate name, candidate email and exam code or name. Scoring owns none of those names: it asks
Attempt whose an attempt is, Candidate who that person is, and Catalog what the exam is called,
through three batch contracts in `buildingblocks/contracts`. The filters are therefore applied
after the names are resolved, which is right for a marking queue and would not be at report
size — paging needs the identity denormalised onto the submission first.

## Watching it run

The API image carries the OpenTelemetry agent and runs it switched off, because
a deployment with nowhere to send telemetry should not pay for producing it.
There is now somewhere to send it:

```bash
docker compose -f infra/compose/compose.yaml \
  -f infra/compose/compose.observability.yaml -p ielts-fullstack up -d
```

That adds three services — an OpenTelemetry collector, Prometheus and Grafana —
and turns the agent on. Grafana is on http://localhost:3000 (`admin`/`admin` on
first run; `GRAFANA_PORT` and `PROMETHEUS_PORT` move them if something already
has those ports). One dashboard is provisioned: autosave latency against the
500 ms NFR-PERF-001 promises, request rate by route, responses that were not
2xx, the grading pipeline, heap, and the database pool.

Four alert rules ship with it. Three are the obvious ones — the API stopped
reporting, autosave went over 500 ms for ten minutes, the outbox started
failing. The fourth is the one worth explaining: **the outbox gave up on a
message.** A dead-lettered event is not retried again, and nothing surfaces
that to a candidate — their paper is submitted, and their result page simply
never fills in.

It is a separate compose file rather than a service in the main one because it
costs about a gigabyte of images and a few hundred megabytes of memory. A laptop
running one class does not need it.

## Deploying it somewhere real

There are two production stacks, and which one is right is not a technical question.

### On a tailnet, with nothing published (what runs today)

`infra/compose/compose.tailscale.yaml` publishes exactly one port — `127.0.0.1:8095` —
and no certificate is obtained, because there is no public name to obtain one for.
`tailscale serve` on the host terminates TLS with a tailnet certificate and forwards
to that port, so the site is reachable only from devices signed in to the tailnet.

```bash
docker compose -f infra/compose/compose.tailscale.yaml \
  --env-file infra/compose/.env.prod -p ielts up -d --build
sudo tailscale serve --bg 8095
```

`tailscale serve` reports success even when something else on the host already holds
`:443` on the wildcard — a system nginx with `listen 443 default_server` will quietly
answer the tailnet URL instead, with its own certificate. Check what actually replies
before believing the printed URL. `docs/runbooks/deploy-tailscale.md` has the fix.

This is the deployment that exists, and the perimeter is load-bearing rather than
belt-and-braces. `SecurityConfig` leaves every path `permitAll()` and lets each
endpoint declare its own rule; `CatalogController` declares none, by design, because
a candidate has to be able to read an exam without an account. So on a public URL,
`GET /api/catalog/exams` hands the passages and the question text to anyone who asks,
and `location /media/` serves the recordings as static files with no authentication
at all. Answer keys are the one thing that stays server-side. That is fine for
material the deployment is licensed to serve, and it is exactly the problem for the
Cambridge material in `docs/content-attribution.md`, which stands on personal,
non-commercial use on a private deployment. The tailnet is what keeps that sentence
true. Full details in `docs/runbooks/deploy-tailscale.md`.

The trade is the tailnet's user limit — fine for a few people, not for a class.

### On a public domain, behind Caddy

`infra/compose/compose.prod.yaml` runs the same images behind Caddy, which obtains
and renews the TLS certificate itself:

```bash
cp infra/compose/.env.prod.example infra/compose/.env.prod   # then fill it in
docker compose --env-file infra/compose/.env.prod \
  -f infra/compose/compose.prod.yaml -p ielts up -d --build
```

Before using this one, settle the licensing question rather than inheriting it: a
public site is the case `content-attribution.md` explicitly says the recorded position
does not cover. Whatever the answer, put an access gate in front of it — the
application will not supply one.

### Either way

Both stacks start with an **empty** catalogue: `IELTS_CATALOG_SEED_ENABLED` is `false`,
so nothing is seeded and content is imported or carried over deliberately. Both take
their secrets from `infra/compose/.env.prod`, which every `${VAR:?}` in them refuses to
start without. Both run the `backup` service, and neither backs up `IELTS_MEDIA_ROOT` —
a database restored without its media is a catalogue whose every recording is a 404.

Three things differ from the local stack, and all three are the point:

- **Only Caddy is published.** The API, PostgreSQL and Redis are not on the host
  network, so the admin console cannot be found by scanning ports. Port 80 stays
  open because the certificate renewal challenge needs it.
- **Every secret is required.** Compose refuses to start rather than fall back to
  a development password, because those are in this repository. Generate each one
  separately with something like `openssl rand -base64 36`.
- **The database is dumped on a schedule** into `IELTS_BACKUP_ROOT`, keeping the
  last `BACKUP_KEEP` (default 14 daily). Put that directory on a different disk if
  there is one. To restore:

  ```bash
  zcat <IELTS_BACKUP_ROOT>/ielts-<timestamp>.sql.gz \
    | docker compose -f infra/compose/compose.prod.yaml \
        --env-file infra/compose/.env.prod -p ielts exec -T postgres \
          psql -U ielts -d ielts_db
  ```

  `--env-file` is needed even here: the `${VAR:?}` guards are evaluated before
  compose works out what you asked it to do, so without it the command fails on a
  missing password rather than reaching `postgres`.

  The dumps carry `--clean --if-exists`, so restoring over a live database replaces
  it. Practise this once before you need it — `docs/runbooks/restore-from-backup.md`
  is the rehearsed version, and it is the one to follow.

Content seeding is off in production: the built-in practice exam exists for local
runs, and content belongs to editors. DNS for `IELTS_DOMAIN` must already point at
the host before the first start, or the certificate cannot be issued.

Rate limiting counts **per caller per minute**, in three separate windows: 10 staff
sign-ins, 15 candidate sign-ins or registrations, and a much larger allowance for
everything else because a NATed classroom is a single caller. The two sign-in windows
are what make guessing a password slow; the public one is there to stop a script, not
to pace candidates, so raise it with `RATE_LIMIT_PUBLIC_API_PER_MINUTE` if a large
group ever sees `429`.

Telling callers apart needs the forwarded header, and that is trusted **only** in the
production compose, where nothing but Caddy can reach the API — anywhere else a caller
could set it themselves and pick a fresh bucket. So under the plain `compose.yaml` every
request arrives from the nginx container and the whole site shares one allowance. That is
fine for a local run or a small class; a deployment serving real candidates should use
`compose.prod.yaml`.

The API reads the caller's address `RATE_LIMIT_TRUSTED_PROXY_HOPS` entries from the **end**
of that header, defaulting to 1 for the Caddy-then-nginx chain the production compose runs.
Put another proxy in front and that number has to go up with it; leave it too low and
everyone lands in one bucket and starts seeing `429`, which is the failure worth having
because you notice it.

Browsers are not allowed to call the API from another origin unless one is named in
`IELTS_CORS_ALLOWED_ORIGINS`. Nothing normally needs it — nginx serves the SPA and proxies
`/api` from the same origin, and so does the dev server.

## UI and performance improvements (2026-09-11)

The implementation and verification record is in
[`docs/ui-performance-improvements.md`](docs/ui-performance-improvements.md).

- The library supports search and signed-in progress filters; Full test means all three
  test sections (Listening, Reading, Writing), and Writing metadata no longer promises two tasks when a paper has one.
- Listening starts with a generated sound check before a timed attempt is created. Playback
  distinguishes buffering from errors and preserves the exam's pause/seek/replay policy.
- Autosave distinguishes local IndexedDB recovery from server acknowledgment. Normal debounce is
  700 ms, with a 5-second maximum scheduling wait during continuous edits. Full-answer snapshots
  remain intentional; no wire-format or database migration is needed for this change.
- The countdown renders independently of the question workspace. Its correction/deadline still
  comes from the server; moving it does not grant the browser authority to end or extend a test.
- Submission shows unanswered/review counts and supports keyboard review. Temporary result-load
  failures offer retry instead of looking like a missing result.
- The marking console loads server-paged complete sittings with teacher scoping; its original
  queue API remains available for existing consumers.
- Hashed JS/CSS uses immutable caching; HTML revalidates. Authenticated API responses and existing
  media access/cache policy are not changed by this optimization.

These are source changes, not an automatic deployment. Existing stacks continue running their
previous images until an explicit rebuild/redeployment. For isolated verification, see
[`tests/README.md`](tests/README.md); never run load tests against the live tailnet database.

## Development

```bash
# backend: needs JDK 25 and a local PostgreSQL; the Maven wrapper brings its own Maven.
# The first command puts the sibling modules in the local repository; after that the
# second one alone is enough.
cd backend
./mvnw install -DskipTests
./mvnw -pl api spring-boot:run                         # http://localhost:5081

# frontend
cd frontend/ielts-web && npm install
VITE_API_PROXY_TARGET=http://localhost:5081 npm run dev  # http://localhost:5173

# checks
cd backend && ./mvnw verify
cd frontend/ielts-web && npm run lint && npm test && npm run build
```

### Checking a running stack

The unit tests check the parts. Three more suites, under `tests/`, check the
product as it is actually served — they need the compose stack up, and CI runs
the first two on every pull request:

```bash
python3 tests/smoke/smoke.py          # sits a paper through the API and marks it
cd tests/e2e && npm ci && npm test    # sits one in a browser
k6 run tests/load/autosave.js         # thirty candidates typing at once
```

`tests/README.md` says what each covers and what it writes. The smoke test is
safe to point at a deployment; the load test is not, because it fills the
database with attempts.

Configuration is environment variables, listed with their defaults in
`backend/api/src/main/resources/application.yml`. The ones that matter locally:

| Variable | Default | |
|---|---|---|
| `IELTS_DB_URL` | `jdbc:postgresql://localhost:5432/ielts_db` | |
| `IELTS_DB_USER` / `IELTS_DB_PASSWORD` | `ielts` / `change-me-local-only` | |
| `SPRING_DATA_REDIS_HOST` | unset | without it, answers are written straight through |
| `ADMIN_JWT_SECRET_KEY` | unset | at least 32 characters, or admin login cannot issue a token |
| `ADMIN_SEED_EMAIL` / `ADMIN_SEED_PASSWORD` | unset | no seed administrator without both |
| `ielts.catalog.seed-enabled` | `true` | set `false` in production; content belongs to editors |
| `CANDIDATE_JWT_SECRET_KEY` | unset | at least 32 characters, or candidate sign-in cannot issue a token |
| `RATE_LIMIT_PUBLIC_API_PER_MINUTE` | `1200` | per caller; a NATed classroom counts as one |
| `RATE_LIMIT_ADMIN_LOGIN_PER_MINUTE` | `10` | per caller; what makes staff password guessing slow |
| `RATE_LIMIT_SIGN_IN_PER_MINUTE` | `15` | per caller; the same, for candidate sign-in and registration |
| `RATE_LIMIT_TRUSTED_PROXY_HOPS` | `1` | proxies that append to the forwarded header |
| `IELTS_CORS_ALLOWED_ORIGINS` | unset | only if the SPA is served from another origin |

Most backend tests start a real PostgreSQL through Testcontainers, so `./mvnw verify` needs
Docker. Without it, run the unit tests alone: `./mvnw test -pl modules/catalog,modules/scoring,modules/attempt,modules/admin`.

The SPA has its own suite — `npm test` in `frontend/ielts-web`, run by CI between the lint and
the build. It covers the parts that decide what a candidate is marked on: the exam clock
(`src/examClock.ts`), the word count a Writing minimum is judged against, and the answer inputs,
including clicking a chosen option again to clear it and the lock on a Choose-TWO question.

Flyway runs the migrations on startup. Each module owns its own under
`modules/<name>/src/main/resources/db/migration`, numbered in its own range (1xx catalog,
2xx attempt, 3xx scoring, 4xx report, 5xx admin, 6xx candidate) so two modules cannot collide
on a version.

Because of those ranges, a new migration in an early range arrives after later ranges have
already run, so `out-of-order` is on. That is safe here and only here: modules own separate
schemas and no migration touches another module's tables, so their relative order carries no
meaning. Order still holds strictly within a module. Two rules follow — **never edit a
migration that has run** (the checksum is what Flyway validates against), and a module added
later brings its own `CREATE SCHEMA` rather than amending `V001`.

Observability is off unless asked for: the image carries the OpenTelemetry Java agent but starts
it disabled. Set `OTEL_JAVAAGENT_ENABLED=true` and `OTEL_EXPORTER_OTLP_ENDPOINT` to turn it on.

`backend/tests/regression-e2e.py` drives a running stack end to end — content ordering,
grading against known answers, the full three-skill sitting, Writing marking, media, the
variants a marker accepts (and the ones it must still refuse), and a paper left to run out of
time coming back marked. It is not part of `mvn verify` because it needs a deployed stack with
real content, and one check moves a deadline into the past with `docker exec` on the database
container, since there is no API for time travel and there should not be one:

```bash
python3 backend/tests/regression-e2e.py
```

## Content licensing

Practice material currently loaded is transcribed from copyrighted Cambridge IELTS books and
from collected Reading PDFs whose edition and publisher are not recorded, and is **not cleared
for public distribution**. It stands on personal, non-commercial use on a private deployment,
not on a licence.

That is why the deployment that runs is the tailnet one. The application enforces none of it:
`/api/catalog/**` is unauthenticated by design and `/media/` is static, so a public URL is
distribution whatever the intent behind it. Read `docs/content-attribution.md` in full before
exposing a deployment beyond the tailnet — it is per-exam, and it records which material is
cleared (the CC BY 4.0 sets) and which is not.
