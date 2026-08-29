# IELTS Simulation Platform

A computer-delivered IELTS practice platform: Listening, Reading and Writing, taken one skill
at a time or as a full three-section sitting, with a server-authoritative timer, autosave, and
objective grading. Writing is marked by a teacher.

Independent practice software. Not affiliated with or endorsed by IELTS test partners. Scores
are practice estimates and are never official IELTS scores.

## Stack

- **Backend** — ASP.NET Core on .NET 10, a modular monolith with one API host and bounded
  modules (Catalog, Attempt, Scoring, Report, Admin). One PostgreSQL database with a schema per
  module; Redis for write-behind autosave buffering.
- **Frontend** — React 19, TypeScript, Vite, Tailwind. A candidate SPA plus an admin console.

See `.agent/architecture.md` for module boundaries and `.agent/constraints.md` for the rules
that changes must respect.

## Run the whole stack

```bash
docker compose -f infra/compose/compose.yaml -p ielts-fullstack up -d --build
```

| Service | URL | Notes |
|---|---|---|
| Candidate SPA | http://localhost:8090 | nginx also proxies `/api` to the API |
| API | http://localhost:8091 | migrations and seed run on startup outside Production |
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

Answer keys live in server-only `AnswerKeyJson`. They never appear in a candidate snapshot, a
score report or the post-submission review, which shows only whether each answer was right.

## Writing marking

Submitted essays queue at `/admin/marking`. A marker records either the four IELTS criteria —
the overall band is their average rounded to the nearest half band — or a single overall band,
plus feedback. The candidate sees "waiting to be marked" until **every** task of their attempt
is marked; Task 2 then counts double towards the Writing band.

## Development

```bash
# backend (needs the .NET 10 SDK and a local PostgreSQL)
cd backend/src/Api/Ielts.Api && dotnet run          # http://localhost:5080

# frontend (proxies /api to 5080)
cd frontend/ielts-web && npm install && npm run dev  # http://localhost:5173

# checks
dotnet build backend/backend.slnx --configuration Release
dotnet test  backend/tests/Ielts.Api.Tests/Ielts.Api.Tests.csproj --configuration Release
cd frontend/ielts-web && npm run lint && npm run build
```

`appsettings.Local.json` is gitignored; copy `appsettings.Local.example.json` and fill in the
connection string. The PostgreSQL integration tests need Docker for Testcontainers; without it,
filter with `--filter "FullyQualifiedName!~PostgreSql"`.

Migrations are hand-written and applied automatically outside Production. In Production, apply
them as an explicit deployment step before serving traffic.

## Content licensing

Practice material currently loaded is transcribed from copyrighted Cambridge IELTS books and is
**not cleared for public distribution**. See `docs/content-attribution.md` before exposing a
deployment beyond its original classroom.
