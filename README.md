# IELTS Simulation Platform

A computer-delivered IELTS practice platform: Listening, Reading and Writing, taken one skill
at a time or as a full three-section sitting, with a server-authoritative timer, autosave, and
objective grading. Writing is marked by a teacher.

Independent practice software. Not affiliated with or endorsed by IELTS test partners. Scores
are practice estimates and are never official IELTS scores.

## Stack

- **Backend** — Spring Boot 4.1 on Java 25, a Maven multi-module build: one API host and five
  bounded modules (Catalog, Attempt, Scoring, Report, Admin) that never reference each other
  directly. One PostgreSQL database with a schema per module, Flyway owning the schema, and
  Redis for write-behind autosave buffering.
- **Frontend** — React 19, TypeScript, Vite, Tailwind. A candidate SPA plus an admin console.

The backend was ported from an ASP.NET Core one, which is still in `backend/` and still runs;
see [Two backends](#two-backends) for why it is kept and how to run it.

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

## Writing marking

Submitted essays queue at `/admin/marking`. A marker records either the four IELTS criteria —
the overall band is their average rounded to the nearest half band — or a single overall band,
plus feedback. The candidate sees "waiting to be marked" until **every** task of their attempt
is marked; Task 2 then counts double towards the Writing band.

## Two backends

`backend-java/` is the Spring Boot host and the one the stack runs. `backend/` is the ASP.NET
Core host it was ported from, kept because running both against the same content is how the
port was checked — and how the next change to either can be.

```bash
# both at once: Java on 8091, .NET on 8081, same Postgres and Redis
docker compose -f infra/compose/compose.yaml -p ielts-fullstack --profile dotnet up -d --build
```

They cannot share a database. The schema is the same shape, but the Java host spells columns in
snake_case where the .NET host quoted them in PascalCase, so each has its own: `ielts_java_db`
and `ielts_db`. Content imported into one does not appear in the other.

## Development

```bash
# backend: needs a JDK 21+ and a local PostgreSQL; the Maven wrapper brings its own Maven.
# The first command puts the sibling modules in the local repository; after that the
# second one alone is enough.
cd backend-java
./mvnw install -DskipTests
./mvnw -pl api spring-boot:run                         # http://localhost:5081

# frontend
cd frontend/ielts-web && npm install
VITE_API_PROXY_TARGET=http://localhost:5081 npm run dev  # http://localhost:5173

# checks
cd backend-java && ./mvnw verify
cd frontend/ielts-web && npm run lint && npm run build
```

Configuration is environment variables, listed with their defaults in
`backend-java/api/src/main/resources/application.yml`. The ones that matter locally:

| Variable | Default | |
|---|---|---|
| `IELTS_DB_URL` | `jdbc:postgresql://localhost:5432/ielts_java_db` | |
| `IELTS_DB_USER` / `IELTS_DB_PASSWORD` | `ielts` / `change-me-local-only` | |
| `SPRING_DATA_REDIS_HOST` | unset | without it, answers are written straight through |
| `ADMIN_JWT_SECRET_KEY` | unset | at least 32 characters, or admin login cannot issue a token |
| `ADMIN_SEED_EMAIL` / `ADMIN_SEED_PASSWORD` | unset | no seed administrator without both |
| `ielts.catalog.seed-enabled` | `true` | set `false` in production; content belongs to editors |

Most backend tests start a real PostgreSQL through Testcontainers, so `./mvnw verify` needs
Docker. Without it, run the unit tests alone: `./mvnw test -pl modules/catalog,modules/scoring,modules/attempt,modules/admin`.

Flyway runs the migrations on startup. Each module owns its own under
`modules/<name>/src/main/resources/db/migration`, numbered in its own range (1xx catalog,
2xx attempt, 3xx scoring, 4xx report, 5xx admin) so two modules cannot collide on a version.

Observability is off unless asked for: the image carries the OpenTelemetry Java agent but starts
it disabled. Set `OTEL_JAVAAGENT_ENABLED=true` and `OTEL_EXPORTER_OTLP_ENDPOINT` to turn it on.

## Content licensing

Practice material currently loaded is transcribed from copyrighted Cambridge IELTS books and is
**not cleared for public distribution**. See `docs/content-attribution.md` before exposing a
deployment beyond its original classroom.
