# Progress Checklist

Status values: `TODO`, `IN_PROGRESS`, `BLOCKED`, `DONE`.

## Phase 1 - Solution Setup and Infrastructure

- [x] `PLAT-001` `DONE` Initialize solution and repository layout.
- [x] `PLAT-002` `DONE` Create shared contract building block; observability/error blocks remain pending.
- [x] `PLAT-003` `DONE` Create API host and module route configuration.
- [x] `PLAT-004` `DONE` Create Catalog, Attempt, Scoring, and Report module skeletons.
- [x] `PLAT-005` `DONE` Add Docker Compose for PostgreSQL, Redis, and RabbitMQ.
- [x] `PLAT-006` `DONE` Add liveness/readiness health checks.
- [x] `PLAT-007` `DONE` Add CI build and frontend lint/build checks; container checks remain pending.
- [x] `PLAT-008` `DONE` Enable nullable reference types, analyzers, warnings-as-errors, and preview language features.
- [ ] `PLAT-009` `TODO` Configure JWT validation and JWKS rotation handling in the API host.
- [x] `PLAT-010` `DONE` Add API-host fixed-window rate limiting baseline; policy hardening remains pending.
- [ ] `PLAT-011` `TODO` Propagate correlation and trusted user context.
- [ ] `PLAT-012` `TODO` Configure OpenTelemetry logs, metrics, and traces.
- [ ] `PLAT-013` `TODO` Configure MassTransit with RabbitMQ if a module extraction or durable async workflow requires it.
- [ ] `PLAT-014` `TODO` Add transactional outbox foundation.
- [ ] `PLAT-015` `TODO` Add versioned Protobuf contracts and compatibility tests.
- [ ] `PLAT-016` `TODO` Add Testcontainers integration-test baseline.

## Phase 2 - Catalog and UI Shell

- [x] `REQ-001` `DONE` Document and approve the English MVP software requirements baseline in `docs/requirements/`.

- [x] `CAT-001` `DONE` Implement Exam and ExamVersion lifecycle baseline.
- [x] `CAT-002` `DONE` Implement Section, Part, QuestionGroup, and Question models.
- [ ] `CAT-003` `IN_PROGRESS` Add JSONB schema validation and publish validation.
- [x] `CAT-004` `DONE` Add Catalog EF Core code-first migration, deterministic seed, and candidate-safe read endpoints.
- [x] `CAT-005` `DONE` Add versioned immutable exam snapshot application contract; use gRPC only if Attempt is later extracted.
- [x] `WEB-001` `DONE` Initialize React SPA shell.
- [x] `WEB-002` `DONE` Implement split-pane workspace and independent scrolling.
- [x] `WEB-003` `DONE` Implement top bar, timer display, and connection status.
- [x] `WEB-004` `DONE` Implement font scaling and four high-contrast themes.
- [ ] `WEB-005` `TODO` Implement question palette, review flags, and part switcher.
- [ ] `WEB-006` `TODO` Add keyboard and accessibility baseline.

## Phase 3 - Attempt, Autosave, Reading, Listening

- [x] `ATT-001` `DONE` Implement prototype attempt state machine.
- [x] `ATT-002` `DONE` Implement prototype start/resume and server-authoritative timer.
- [ ] `ATT-003` `TODO` Implement answer mutation schema and idempotency.
- [ ] `ATT-004` `TODO` Implement Redis latest-state and mutation buffering.
- [ ] `ATT-005` `TODO` Implement PostgreSQL batch flush worker and upserts.
- [ ] `ATT-006` `TODO` Implement per-attempt lock and submit serialization.
- [ ] `ATT-007` `TODO` Implement IndexedDB recovery and reconnect replay.
- [ ] `WEB-007` `TODO` Implement highlight and note engine.
- [ ] `WEB-008` `TODO` Implement matching drag/drop with unassign and keyboard path.
- [ ] `WEB-009` `TODO` Implement inline gap-fill renderer.
- [ ] `WEB-010` `TODO` Implement Listening audio controller.

## Phase 4 - Writing, Scoring, Reporting

- [x] `WEB-011` `DONE` Implement Writing editor with spellcheck/autocorrect disabled.
- [x] `WEB-012` `DONE` Implement shared Writing word counter utility; automated test runner remains pending.
- [ ] `SCORE-001` `TODO` Consume AttemptSubmittedEvent idempotently.
- [ ] `SCORE-002` `TODO` Implement objective evaluators and normalization rules.
- [ ] `SCORE-003` `TODO` Implement versioned raw-to-band conversion.
- [ ] `SCORE-004` `TODO` Publish AttemptGradedEvent.
- [ ] `REPORT-001` `TODO` Build report read model and JSON endpoint.
- [ ] `REPORT-002` `TODO` Add asynchronous PDF generation and status endpoint.

## Phase 5 - Resilience and Production Hardening

- [ ] `REL-001` `TODO` Test submit/deadline/answer race conditions.
- [ ] `REL-002` `TODO` Test duplicate commands and duplicate events.
- [ ] `REL-003` `TODO` Load test high-concurrency autosave.
- [ ] `REL-004` `TODO` Test network drops, refresh, reconnect, and timer drift.
- [ ] `REL-005` `TODO` Test broker, Redis, and PostgreSQL failure recovery.
- [ ] `REL-006` `TODO` Complete security and HTML sanitization review.
- [ ] `REL-007` `TODO` Complete observability dashboards, alerts, and runbooks.
- [ ] `REL-008` `TODO` Complete staging UAT and release checklist.

## Verification Evidence

- Catalog domain, EF Core context/configuration, seed data, migration, and read endpoints are implemented; Attempt, Scoring, and Report remain skeletons.
- Backend solution: `backend/backend.slnx` contains the API host, four bounded modules, and shared contracts.
- Backend verification: `dotnet restore backend/backend.slnx` and `dotnet build backend/backend.slnx --configuration Release --no-restore`.
- Frontend verification: `npm install`, `npm run lint`, and `npm run build` in `frontend/ielts-web`.
- Docker Compose is defined but not run because Docker is unavailable in this WSL environment.
- No automated tests exist yet. Catalog migration `20260825040421_InitialCatalog` was applied to the local Windows PostgreSQL `ielts_db` database; seeded list and detail endpoints were manually verified without answer keys in the response.
- Requirements verification: `docs/requirements/` contains the approved MVP scope, glossary, journeys, functional and non-functional requirements, business rules, acceptance criteria, and out-of-scope decisions.
- Snapshot contract verification: `ICatalogExamSnapshotProvider` is exposed through shared contracts; Catalog projects only published versions into `PublishedExamSnapshot` and excludes `AnswerKeyJson`. Automated tests remain pending because no test project exists yet.
- Prototype verification: the SPA selects the seeded exam, creates/starts/resumes an attempt, renders the candidate-safe snapshot, and displays the server deadline. Frontend lint/build passed previously; the latest run is blocked by missing native optional dependencies in the existing `node_modules` for `oxlint` and `rolldown`.
- Answer prototype verification: the SPA debounces answer changes into `/api/attempts/{id}/answers/batch`, the server applies monotonic sequence acceptance, and resume returns the persisted candidate answer map.
- Backend build verification: `"C:\Program Files\dotnet\dotnet.exe" build backend/backend.slnx --configuration Release` passed with 0 warnings and 0 errors.
- Writing workspace verification: `npm install`, `npm run lint`, `npm run build`, and `npx tsc -b` passed in `frontend/ielts-web`; Vite produced a production bundle.
- Writing contract verification: Catalog seed adds published version 2 with stable Task 1/2 Essay question IDs and prompts; Attempt create accepts `sectionType`, persists it, starts with that section duration, and returns `lastAcceptedSequence`.
- A new Attempt EF migration `20260825143000_AddAttemptSectionType` adds the persisted section identity; existing attempts default to Listening during migration.
- Runtime migration/seed verification: Development startup on `http://localhost:55566` inserted Catalog version 2 using `INSERT` statements, baselined the existing Attempt table, applied `AddAttemptSectionType`, and reached `Now listening` without the prior concurrency exception.
