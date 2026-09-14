# Progress Checklist

Status values: `TODO`, `IN_PROGRESS`, `BLOCKED`, `DONE`.

## Cloudflare connector preparation (2026-09-12)

- [x] `OPS-CF-001` `DONE` Installed `cloudflared 2026.9.1` on the existing Ubuntu
  24.04 amd64 VPS from the official signed Cloudflare APT repository. Host files:
  `/usr/share/keyrings/cloudflare-public-v2.gpg` and
  `/etc/apt/sources.list.d/cloudflared.list`. No other packages upgraded and no
  application containers restarted. `cloudflared --version` and
  `curl -f http://127.0.0.1:8095/health/ready` passed (`Healthy`, HTTP 200).
- [x] `OPS-CF-002` `DONE` User installed the tunnel service privately; fresh
  `systemctl is-active cloudflared` returns `active`. User reports the hostname works
  with public Bypass. No independent public routing/Access audit is claimed.

## Reading note-completion repair (2026-09-12; deployed)

- [x] `UX-NOTES-001` Inline single-word inputs preserve source notes, paragraphs,
  question IDs, Review flags and palette focus; strict mapping falls back safely.
- [x] `TEST-NOTES-001` Sixteen Reading unit cases, browser typing/save/reload/review,
  desktop/mobile layout and WCAG scan. Full verification record and known unrelated
  admin debounce race: `docs/reading-note-completion.md`.
- [x] `DOC-NOTES-001` Architecture, UI rules, active context and repair record updated.
- [x] `DELIVERY-NOTES-001` User-requested deploy: rebuilt and recreated only web/API;
  public/loopback new assets match, readiness Healthy, 18 exams, no new migrations.
  Six post-deploy Chromium checks passed using mocked API traffic.
  PostgreSQL/Redis start times unchanged; old web/API images retained for rollback.
  Git commit/push and automatic production delivery remain separate, not performed.

Latest local changes: [2026-09-12 Reading notes](../docs/reading-note-completion.md).
Earlier dated implementation notes (including .NET commands) are historical; the active runtime
is the Java 25 API host and React SPA described in `.agent/active-context.md`.

## Phase 1 - Solution Setup and Infrastructure

- [x] `PLAT-001` `DONE` Initialize solution and repository layout.
- [x] `PLAT-002` `DONE` Create shared contract building block; observability/error blocks remain pending.
- [x] `PLAT-003` `DONE` Create API host and module route configuration.
- [x] `PLAT-004` `DONE` Create Catalog, Attempt, Scoring, and Report module skeletons.
- [x] `PLAT-005` `DONE` Add Docker Compose for PostgreSQL, Redis, and RabbitMQ.
- [x] `PLAT-006` `DONE` Add liveness/readiness health checks.
- [x] `PLAT-007` `DONE` Add CI restore/build/test and frontend lint/build checks; verify the API container build.
- [x] `PLAT-008` `DONE` Enable nullable reference types, analyzers, warnings-as-errors, and preview language features.
- [ ] `PLAT-009` `TODO` Configure JWT validation and JWKS rotation handling in the API host. (Deferred: single symmetric-key issuer is the current MVP baseline; revisit at multi-service extraction.)
- [x] `PLAT-010` `DONE` Add API-host fixed-window rate limiting baseline; policy hardening remains pending.
- [x] `PLAT-011` `DONE` Propagate correlation IDs: API middleware strips user-supplied values, assigns per request, returns header, and pushes into log scope.
- [x] `PLAT-012` `DONE` OpenTelemetry baseline (opt-in via `OpenTelemetry:Enabled`): ASP.NET/HTTP/runtime instrumentation with OTLP export on OpenTelemetry 1.18.0.
- [ ] `PLAT-013` `TODO` Configure MassTransit with RabbitMQ if a module extraction or durable async workflow requires it.
- [x] `PLAT-014` `DONE` Transactional outbox dispatch: shared `Ielts.BuildingBlocks.Outbox` polling dispatcher with keyed module stores, exponential backoff, dead-letter, and per-module registration (attempt + scoring).
- [ ] `PLAT-015` `TODO` Add versioned Protobuf contracts and compatibility tests.
- [x] `PLAT-016` `DONE` Add API smoke-test project and PostgreSQL Testcontainers coverage for Attempt mutation and submission persistence.

## Phase 2 - Catalog and UI Shell

- [x] `REQ-001` `DONE` Document and approve the English MVP software requirements baseline in `docs/requirements/`.

- [x] `CAT-001` `DONE` Implement Exam and ExamVersion lifecycle baseline.
- [x] `CAT-002` `DONE` Implement Section, Part, QuestionGroup, and Question models.
- [x] `CAT-003` `DONE` Add versioned JSONB content validation, canonical hashing, and publish validation baseline.
- [x] `CAT-004` `DONE` Add Catalog EF Core code-first migration, deterministic seed, and candidate-safe read endpoints.
- [x] `CAT-005` `DONE` Add versioned immutable exam snapshot application contract; use gRPC only if Attempt is later extracted.
- [x] `WEB-001` `DONE` Initialize React SPA shell.
- [x] `WEB-002` `DONE` Implement split-pane workspace and independent scrolling.
- [x] `WEB-003` `DONE` Implement top bar, timer display, and connection status.
- [x] `WEB-004` `DONE` Implement font scaling and four high-contrast themes.
- [x] `WEB-005` `DONE` Implement Reading question palette, persisted review flags, and part switcher baseline.
- [x] `WEB-006` `DONE` Add keyboard and accessibility baseline. (Skip links, dialog Escape/focus, ARIA labels, keyboard pane resizer with arrow/Home/End, keyboard highlight removal, Space/Enter radio deselect, keyboard path for matching unassign.)

## Phase 3 - Attempt, Autosave, Reading, Listening

- [x] `ATT-001` `DONE` Implement prototype attempt state machine.
- [x] `ATT-002` `DONE` Implement prototype start/resume and server-authoritative timer.
- [x] `ATT-003` `DONE` Implement typed answer/review mutation schema with per-client sequence idempotency and snapshot validation.
- [x] `ATT-004` `DONE` Implement Redis latest-state and mutation buffering (StackExchange.Redis; per-client namespaced hash + bounded stream; falls back to PostgreSQL path when unavailable).
- [x] `ATT-005` `DONE` Implement PostgreSQL batch flush worker with per-attempt distributed lock, newer-sequence-only upsert, flush-lag tracking, and submit-time flush.
- [x] `ATT-006` `DONE` Implement PostgreSQL row-lock submit serialization, immutable submission snapshot, idempotency key, and transactional outbox baseline.
- [x] `ATT-007` `DONE` Implement IndexedDB recovery and reconnect replay.
- [x] `WEB-007` `DONE` Implement highlight and note engine. (Selection-based highlights with text-quote anchors and a notes panel anchored to the passage; both client-only in the `ielts-annotations` IndexedDB database, surviving refresh; decision 2026-08-27.)
- [x] `WEB-008` `DONE` Implement matching drag/drop with unassign and keyboard path (click-to-select, chip drag, select element, per-question unassign).
- [x] `WEB-009` `DONE` Implement inline gap-fill renderer plus table-completion skeleton and summary-completion word-bank renderers.
- [x] `WEB-010` `DONE` Implement Listening audio controller honoring `allowPause`/`allowSeek`/`allowReplay` with volume, replay, and placeholder audio asset; launcher Listening tab activated.
- [x] `WEB-013` `DONE` Implement Reading split-pane passage and question renderers for Catalog schema V1.
- [x] `WEB-014` `DONE` Implement skill-tab launcher with Reading default and latest published exam projection.
- [x] `WEB-015` `DONE` Implement Admin SPA router, login, exam catalog, JSON/manual import, draft answer-key editor, and publish workflow.

## Phase 4 - Writing, Scoring, Reporting

- [x] `WEB-011` `DONE` Implement Writing editor with spellcheck/autocorrect disabled.
- [x] `WEB-012` `DONE` Implement shared Writing word counter utility; automated test runner remains pending.
- [x] `SCORE-001` `DONE` Consume AttemptSubmittedEvent idempotently (scoring inbox keyed by eventId; idempotent redelivery verified).
- [x] `SCORE-002` `DONE` Implement objective evaluators and normalization rules (trim/case/whitespace collapse, alternate answers, multiple-select combinations, Essay=PendingManual).
- [x] `SCORE-003` `DONE` Implement versioned raw-to-band conversion (BandConversionTable V1, flagged provisional, minimum band floor for any correct answer).
- [x] `SCORE-004` `DONE` Publish AttemptGradedEvent through the scoring outbox and dispatcher.
- [x] `REPORT-001` `DONE` Build report read model and JSON endpoint (`GET /api/reports/attempts/{id}`) plus SPA result view.
- [x] `REPORT-002` `DONE` Add asynchronous PDF generation and status endpoint (queue job + worker with SKIP LOCKED + status/file endpoints; dependency-free PDF writer).

## Phase 4A - Admin and Catalog Verification

- [x] `ADM-001` `DONE` Add Admin password hashing unit coverage.
- [x] `ADM-002` `DONE` Add PostgreSQL HTTP coverage for Admin authentication and Catalog import, duplicate, answer-key, publish, immutable, and candidate-safe flows.
- [x] `ADM-003` `DONE` Add Admin/Editor roles with policy split: Editor can import and edit answer keys; only Admin can publish and manage users.
- [x] `ADM-004` `DONE` Add immediate token revocation via JWT `tokenVersion`/`IsActive` validation on every authenticated request.
- [x] `ADM-005` `DONE` Add admin user management endpoints (list, create, reset password, activate/deactivate) with self-deactivation and last-admin guards.
- [x] `ADM-006` `DONE` Add Admin SPA user management page, account self-service password change, and logout.
- [x] `ADM-007` `DONE` PostgreSQL integration suite passes (19/19) including role boundaries, immediate token revocation on deactivation/password reset, self-deactivation guard, and migration `AddAdminRolesAndTokenRevocation` apply.

## Phase 6 - Full Skill Coverage

- [x] `CAT-006` `DONE` Optional candidate-facing images on question groups and questions (`image { url, alt }` in JSONB; no migration). Publication rejects a figure without alt text. A group-level figure overrides one inherited from its part.
- [x] `CAT-007` `DONE` Multi-skill import: a source may carry a `sections` array of Reading/Writing/Listening; the legacy top-level `passages` shape still imports as Reading.
- [x] `CAT-008` `DONE` `multiple-select` source type maps to `QuestionType.MultipleSelect`; the source `accepted_answers` list becomes the single correct combination and `maxSelections` reaches the renderer.
- [x] `CAT-009` `DONE` Question groups are ordered for display by their lowest question number. Ordering by `Id` had shown groups out of order to candidates. `ComputeContentHash` still orders by `Id`, so published content hashes are unchanged.
- [x] `ADM-008` `DONE` Admin can delete a Draft exam version; Published versions return 403.
- [x] `ADM-009` `DONE` Admin exam builder covers Reading, Writing and Listening, with image and word-bank fields.
- [x] `WEB-016` `DONE` Candidate answers are `string | string[]`; MultipleSelect renders Inspera-style checkboxes that lock at the allowed count.
- [x] `WEB-017` `DONE` Post-submission review shows the candidate's own answer and a correct/incorrect mark. Correct answers are never shown.
- [x] `WEB-018` `DONE` Launcher lists every published exam (previously only the first) and adds a Full test mode.
- [x] `WEB-019` `DONE` One audio player per Listening part; it had previously rendered once per question group.
- [x] `SCORE-005` `DONE` Writing marking: `scoring.writing_submissions`, an admin marking queue, four-criteria or single-band marking, and a `WritingMarked` event consumed by Report. Task 2 is weighted double.
- [x] `ATT-008` `DONE` `attempt.test_sessions` sequences Listening -> Reading -> Writing as one sitting. Each section stays an ordinary attempt with its own deadline and submission, so timer and submit semantics are unchanged. Advancing is refused while the current section still accepts answers.

## Phase 5 - Resilience and Production Hardening

- [x] `REL-001` `DONE` Test submit/deadline/answer race conditions (parallel submits one submission; parallel same-sequence mutations one Accepted; late mutation after submit rejected).
- [x] `REL-002` `DONE` Test duplicate Attempt mutation and submit commands against PostgreSQL.
- [ ] `REL-003` `IN_PROGRESS` Load test high-concurrency autosave. (k6 harness landed at `tests/load/autosave.js`, asserting NFR-PERF-001 as a threshold, with a `Load test` workflow to run it on demand. Validated end to end at 3 VUs; a 30-VU run on a machine worth quoting has not been done, so no number is claimed yet.)
- [x] `REL-009` `DONE` End-to-end suites against a running stack: `tests/smoke/smoke.py` (API: sits and marks a paper, plus the refusals) and `tests/e2e` (Playwright: the same paper in a browser, and resume after a refresh). Both run in CI on every pull request.
- [x] `REL-004` `DONE` Test network drops, refresh, reconnect, and timer drift (server-side resume/replay ordering and post-submit rejection; browser-side IndexedDB replay verified earlier).
- [ ] `REL-005` `TODO` Test broker, Redis, and PostgreSQL failure recovery. (Redis-unavailable fallback covered by tests; full chaos scenarios remain pending.)
- [x] `REL-006` `DONE` Complete security and HTML sanitization review (no raw HTML/dangerouslySetInnerHTML anywhere; CSP and security headers added to the SPA nginx edge; spellcheck disabled in Writing).
- [x] `REL-007` `DONE` `infra/compose/compose.observability.yaml` adds a collector, Prometheus and Grafana as an opt-in profile and turns the agent on. Verified running, not just written: Prometheus scrapes the collector (`ielts-api up`), all four alert rules load and evaluate, Grafana provisions the datasource and the dashboard, and a query returns real series. The Micrometer bridge had to be enabled explicitly — without `OTEL_INSTRUMENTATION_MICROMETER_ENABLED` the JVM and HTTP metrics arrive and the ones written on purpose do not. Runbooks are not written; the alert annotations carry what to do.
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
- Platform baseline verification: CI YAML indentation is valid and now runs `dotnet test`; the API Dockerfile publishes from the repository-root build context, `.dockerignore` reduces the context, and `docker build --file backend/Dockerfile --tag ielts-api:baseline .` passed.
- API test baseline verification: `Ielts.Api.Tests` is included in `backend/backend.slnx`; Release build passed with 0 warnings/errors and 2 production-environment smoke tests passed without requiring PostgreSQL.
- Local execution configuration: the API launch profile uses the `Local` environment at `http://localhost:5080` (HTTP only), loads ignored `appsettings.Local.json`, and the Vite `/api` proxy targets the same port. Ports 55564/55565 were abandoned because they fall inside Hyper-V excluded port ranges (55410-55809), which caused SocketException 10013 bind failures. The tracked `appsettings.json` contains no password.
- Latest frontend verification: `npm run lint` and `npm run build` passed; Vite produced a production bundle.
- Catalog schema verification: Release build passed with 0 warnings/errors and 5 tests passed, including valid publication, invalid-schema rejection, and canonical JSON hashing.
- Catalog version 3 runtime verification: Local startup inserted a new immutable graph without changing version 2; `GET /api/catalog/exams` returned versions 1/2/3 and the version 3 detail route returned Listening/Reading/Writing schema V1 content with no `acceptedAnswers`, `answerKey`, `correctAnswer`, or `isCorrect` fields.
- Catalog persistence impact: content schema V1 reuses existing JSONB columns and required no EF migration. Listening version 3 declares practice controls (pause/seek/replay) in candidate-safe media metadata; the referenced audio asset is still pending.
- Attempt migration `20260825210000_AddMutationAndSubmissionIntegrity` adds review flags, per-client sequences, submit idempotency, immutable submission JSONB, and `attempt.outbox_messages`; it was applied successfully to local PostgreSQL.
- Attempt runtime verification: a version 3 Reading attempt returned `Accepted`, `Duplicate`, and `Stale` mutation outcomes; restored the answer and review flag; then returned `Submitted`, idempotent `Duplicate`, and conflicting-key `Conflict`. Submission and one outbox message committed together.
- Attempt HTTP verification: invalid mutation shapes return 400, stale/late mutations return 409, and conflicting/late submit returns 409. Release build passed with 0 warnings/errors and all 8 tests passed.
- Writing SPA contract verification: the existing editor now persists a stable browser client-instance ID and sends schema V1 answer mutation batches; frontend lint/build passed.
- Candidate Catalog contract verification: `GET /api/catalog/exams` on Local API `http://localhost:55567` returned one latest exam (version 3) with Listening/Reading/Writing duration, part count, and question count metadata. Older immutable versions remain in PostgreSQL and the version detail route is unchanged. No migration was required.
- Reading browser verification: Vite at `http://localhost:5177` proxied the verified API. Playwright confirmed one launcher exam, no visible Version 1/2/3 labels, four skill tabs, a 60-minute Reading attempt, answer/review autosave and restore after reload, and successful submit with all inputs disabled afterward.
- Reading layout verification: at 1440x900 the exam shell remained 900px high and the question pane independently scrolled 1,244px of content in a 706px pane. At 390x844 the shell matched the viewport, had no horizontal overflow, and exposed one Reading pane at a time.
- Latest verification: Windows .NET SDK Release build passed with 0 warnings/errors and all 9 backend tests passed. Frontend `npm run lint` and `npm run build` passed.
- Recovery/sidebar verification: frontend persists answer/review batches to IndexedDB before transmission, removes only Accepted/Duplicate batches, replays later local sequences after server resume/reconnect, and blocks submit if local replay cannot finish. Desktop Reading now uses a dynamic passage-grouped sidebar; mobile exposes the same navigator as an explicit panel. `npm run lint`, `npm run build`, `git diff --check`, Release backend build, and all 9 backend tests passed.
- Draft external content import: Local `Catalog:DraftImportRoot` can load three CC BY 4.0 AI-generated Academic Reading source files as independent, unpublished Catalog Draft graphs. Candidate definitions exclude source `answer` and `is_correct` fields; normalized keys are server-only. `Ielts.Catalog` Release build passed with 0 warnings/errors and `Ielts.Api.Tests` passed 10 tests. Full API/solution rebuild was blocked only because two existing `Ielts.Api` processes held the Release `Ielts.Catalog.dll` lock.
- Attempt PostgreSQL integration verification: `Ielts.Api.Tests` now uses a PostgreSQL 17 Testcontainers fixture with Development migration/seed startup. HTTP tests confirm an accepted answer/review batch is durably restored after a subsequent request, duplicate mutation returns `Duplicate`, a submit key is idempotent, conflicting submit keys return 409, and exactly one `AttemptSubmitted` outbox record persists. `dotnet.exe test backend/tests/Ielts.Api.Tests/Ielts.Api.Tests.csproj --configuration Release --no-restore -p:BaseOutputPath="D:\IeltsSimulationProject\.artifacts\test-output\"` passed 12 tests. The isolated output path avoids DLL locks held by existing local API processes.
- Admin/Catalog verification: Admin SPA lint/build passes. `AdminCatalogPostgreSqlIntegrationTests` covers unauthorized access, seeded JWT login, import and duplicate detection, draft answer-key update, publish and idempotent duplicate publish, immutable published versions, and candidate-safe responses. The test project builds with 0 warnings/errors and the non-PostgreSQL filter passes 11 tests. PostgreSQL Testcontainers execution is currently blocked because Docker is unavailable at `npipe://./pipe/docker_engine`; rerun it with Docker enabled.
- Roles and revocation verification: full solution Release build passed with 0 warnings/errors. All 19 tests pass including PostgreSQL Testcontainers: Editor can import and edit answer keys but receives 403 on publish and user management; deactivating a user or resetting a password rejects previously issued JWTs immediately (401) and blocks old-password login; self-deactivation returns 400; user listings never expose password hashes. Migration `AddAdminRolesAndTokenRevocation` applied successfully inside the fixture.
- Candidate launcher verification: the library header now links to `/admin`; frontend lint/build pass after the change.
- English UI verification: all admin SPA copy was translated to English (NFR-UX-003) and dates use `en-US`; `npm run lint` and `npm run build` pass. Live API verification on `http://localhost:5080`: admin login returned a token and `GET /api/admin/users` returned the seeded Admin with role/active fields, confirming the role migration applied to the local database.
- Scoring/Report verification: full solution Release build passed with 0 warnings/errors and all 32 tests pass (unit graders/band conversion, draft import shapes, PostgreSQL submit→graded→report→PDF workflow, idempotent redelivery, parallel submit/mutation races, post-submit late mutation rejection). Docker (WSL) was available this session, so the PostgreSQL Testcontainers suite ran end to end.
- Local API/Docker stack verification: `Catalog:DraftImportRoot` in the ignored Local settings now uses the Windows path `D:\ielts-project-ref\ielts-ai-dataset`, so the Windows .NET host can read the source dataset; the previous WSL-style path silently skipped the import.
- Draft publish verification: all three CC BY drafts (SYNTHETIC-001 41q, BAND-9-001 39q, BAND-8-001 40q) imported with complete answer keys (one question per answer-bearing blank), passed publication validation, and were published via `POST /api/admin/catalog/exams/{examId}/versions/{versionId}/publish`. Candidate-safe E2E on the new exam covered 7 question types (TFNG, YNNG, GapFill, MultipleChoice, Matching, MatchingHeadings, TableCompletion) through save/submit/grade/report.
- Docker full-stack verification: `ielts-api` and `ielts-web` images build from the repository root (`backend/Dockerfile`, `frontend/ielts-web/Dockerfile` with nginx + /api proxy + CSP). `docker compose -f infra/compose/compose.yaml -p ielts-fullstack up -d` brings up postgres+redis+api+web; healthchecks pass (api uses a bash /dev/tcp probe because wget is absent from the aspnet image; the runtime image installs libgssapi for wget-capable clients). E2E through the nginx edge on port 8090: correlation header, Redis-buffered save (`durableState: Buffered`), flush-worker persistence, submit, grading (band 4.0 provisional), and PDF download all verified.
- Listening verification: placeholder silence MP3 (90s, valid MPEG-1 Layer III frames) serves from `/media/listening-practice-1.mp3`; the SPA audio controller enforces media policy flags; launcher Listening tab starts attempts. `npm run lint`/`npm run build` pass.
- Inspera UI alignment verification: right sidebar removed; flat white top bar with centered timer (red at 5:00, faster pulse + alert icon at 2:00), Save/Exit/Submit controls, and a pulsing "Audio is playing" indicator during Listening playback. Fixed bottom question bar (part-grouped, answered/current/flagged states) now shared by Reading, Listening, and Writing. Reading/Writing panes became a draggable keyboard-accessible split with a persisted ratio. MCQ/TFNG/YNNG support click-again and Space/Enter deselect to an empty string (server accepts empty-string mutations). Word count moved into the editor statusbar. Highlight (selection → popover → `mark`, click/Enter to remove) and notes panel are client-only in IndexedDB (`ielts-annotations`), surviving refresh. Practice-tool decision: copy/paste and Ctrl+F remain enabled. Playwright E2E through the Docker nginx edge (8090): 19/19 Reading (layout, nav states, deselect, flag, resize, highlight create/remove/refresh-recover, notes recover, submit → result) and 15/15 Listening/Writing/mobile (audio indicator on/off, word count, task switch, no horizontal overflow at 390px, full-width notes panel). `npm run lint`, `npm run build`, and `tsc -b` pass. No backend, API contract, or migration changes.

## Backend migration to Spring Boot (2026-08-29)

- [x] `MIG-001` `DONE` Port the backend from ASP.NET Core to Spring Boot 4.1 on Java 25, as a Maven multi-module build in `backend/`. All 37 routes, all five modules, Flyway-owned schema, Redis write-behind buffer, transactional outbox, and the hand-written PDF writer.
- Verification was comparison, not inspection: both hosts ran side by side against the same content and their responses were diffed request by request. All five published exam versions return byte-identical detail responses; a full sitting (create, start, answer, submit, grade, report) matches at every step; the generated PDF is byte-identical at 4,434 bytes; the writing-marking document matches field for field.
- Compatibility pinned by test: PBKDF2 password hashes written by the .NET host verify under Java; the content hash reproduces the stored hash for every version published through the publication path; the seeded exam reproduces both its hashes, including the legacy version's separate simpler one; deterministic import ids match the ids two real imported exams carry.
- Defects found and fixed during the port: unauthenticated requests answered 403 with a body whose `error` field meant something else to the SPA; the JWT issuer was self-consistent but wrong; the correlation-id filter trusted the caller's header; `save` on an assigned-id entity merged instead of inserting, reassigning one exam's parts to another; `@Transactional` on a self-invoked method released the row lock immediately, so four concurrent submits all succeeded.
- 90 backend tests pass. `docker compose ... up -d --build` runs the Java host; `--profile dotnet` adds the .NET one on 8081 for comparison.

## Correctness and hardening pass (2026-08-30)

An audit of the whole platform, then the five things it found, in the order they mattered.

- [x] `ATT-009` `DONE` Running out of time produces a marked paper. `Attempt.sealExpired` freezes an overdue attempt into the same immutable submission snapshot a submit produces, stamped at the deadline; `AttemptExpiryWorker` sweeps every two seconds under a row lock, draining the Redis buffer first; `V203` indexes the sweep. Status stays `Expired` — the candidate did not submit — but it is graded, reported and reviewable like any other. `applyBufferedState` now refuses once a submission exists. Before this, a candidate who let the clock reach zero, or closed the laptop, lost the sitting: no snapshot, no event, no score.
- [x] `WEB-020` `DONE` The countdown is measured against the server. `GET /api/time` returns only `serverNowUtc`; the SPA keeps an offset corrected for half the round trip and re-measures on load, every 60s, on `visibilitychange`, on `online`, and before submit. The previous code read the server clock once and overwrote it with `Date.now()` a second later, so a browser ten minutes fast showed ten minutes less time than the candidate had. At zero the SPA stops taking answers and waits for the server rather than submitting.
- [x] `SEC-001` `DONE` Rate limiting reads the forwarded chain from the right, one entry per `trusted-proxy-hops`, and validates the entry is an address. This was raised as a spoofable bucket; it was not — Caddy discards a caller-supplied `X-Forwarded-For` and writes what it observed, measured against the real containers, so the previous leftmost read was already correct. Kept as defence in depth because the two readings fail differently: from the left fails open and silently, from the right fails closed and loudly.
- [x] `SEC-002` `DONE` Candidate sign-in and registration are counted in their own window (15/min) rather than the 1200/min public one, which allowed password guessing at over a thousand tries a minute.
- [x] `SEC-003` `DONE` An attempt that belongs to a signed-in candidate is theirs alone. Read, start, answer, submit, test session and report all check it and answer not-found to anyone else. `AttemptAccessPolicy` in the contracts block is how Report asks. Anonymous attempts stay open to whoever holds the id, which is the documented product decision. Previously anyone with an attempt id could read another candidate's answers or submit their test for them.
- [x] `SEC-004` `DONE` CORS allows no origin unless one is named in `ielts.cors.allowed-origins`; it previously allowed every origin, so any page a candidate visited could call the API from their browser and read the response.
- [x] `SEC-005` `DONE` `/media/` responses carry the security headers again. nginx replaces the whole `add_header` set when a location declares one of its own, so the CSP, nosniff, framing and referrer rules were being dropped from exactly the files an editor uploads.
- [x] `TEST-001` `DONE` The SPA has a test suite: vitest and Testing Library, 30 tests over the exam clock (`src/examClock.ts`, extracted for this), the word count a Writing minimum is judged against, and the answer inputs — including deselect-to-empty and the Choose-TWO lock. `npm test` runs in CI between lint and build. There had been none: 7,600 lines of SPA, holding the timer, autosave and every answer, checked only by `tsc` and a linter.
- [x] `SCORE-006` `DONE` Answer equivalence V1: optional leading article, hyphen written as a space or run together, typographic punctuation folded, surrounding punctuation dropped, and a fixed British/American spelling list. Versioned, because it decides marks. Measured first — of 446 published written-answer questions 430 carried exactly one accepted answer, and no key retained the bracket or slash convention a Cambridge key is printed with, so a candidate writing "the harbour" against a key of "harbour" lost the mark. Deliberately still wrong: spelling mistakes, singular against plural, synonyms, word order, and any dialect pair not on the list — a blanket `-ise`/`-ize` rule was rejected because it accepts "surprize". 45 tests, more of them negative than positive. The admin key editor now states which variants are automatic and which still have to be listed.


## Marking queue context (2026-08-30)

- [x] `MARK-001` `DONE` The Writing marking queue names who sat the paper and which exam it came from. It previously listed UUIDs only — a marker saw "Task 1 · 268 words · 30/08" and nothing else, so with a class-sized queue they could not tell whose essay was in front of them. `WritingQueueAttempt` now carries `candidateName`, `candidateEmail`, `examCode` and `examName`; a walk-in sitting nobody signed in for keeps them null, which is a real state and not missing data.
- [x] `MARK-002` `DONE` The queue groups by attempt rather than by essay. Task 2 counts double towards the Writing band and the candidate sees no band until both tasks are marked, but the two were shown as unrelated rows, so Task 2 was marked blind to Task 1. A row is now an attempt with its tasks under it, carrying `taskCount`/`markedTaskCount` and a `PendingReview`/`PartiallyMarked`/`Marked` state. Filtering by status matches individual tasks and then widens to every task of the attempts that matched, so a half-marked attempt stays in the pending queue *with* the band its first task already holds.
- [x] `MARK-003` `DONE` `GET /api/admin/marking/writing` accepts `examId` and `q`. `q` searches candidate name, candidate email, exam code and exam name, case-insensitively. Both are applied after the names are resolved, because the text being searched belongs to three other modules; that is affordable at the size of a marking queue and would not be at report size. Paging is deliberately not implemented — see the note in `getQueue`: it requires denormalising identity onto the submission first.
- New contracts, because Scoring owns none of this and must not read another module's tables: `AttemptCandidateDirectory` (Attempt — whose is this attempt), `CandidateDirectory` (Candidate — name and email, and nothing that could widen into an auth path), `CatalogExamDirectory` (Catalog — an exam's label without loading its content, which `CatalogExamSnapshotProvider` would). All three are batch lookups so a page of fifty papers is three round trips, not a hundred and fifty.
- Verification: full backend reactor build passed, all modules SUCCESS, 0 failures and 0 errors. `WritingMarkingPostgreSqlIntegrationTests` went from 5 to 8 tests, adding: the queue is labelled with the candidate who signed in and the exam code, and is findable by either, case-insensitively; a walk-in sitting shows no name but still shows its exam; a half-marked attempt stays in the pending queue showing Task 1's band; a fully marked attempt leaves it. Frontend `tsc -b`, `npm run lint`, `npm test` (30) and `npm run build` all pass.
- Response shape changed: the route returns `{ attempts: [...] }` where it returned `{ items: [...] }`. The SPA and this test were its only consumers and both moved; no compatibility shim was added, per the rule against compatibility code without a concrete consumer requirement.
- Not done in this slice, and still open: inline annotation on the essay, band descriptors beside the criteria dropdowns, per-criterion feedback, and admin access to a candidate's full attempt report (`/api/reports/attempts/{id}` still answers 404 to staff because `mayAccess` only knows candidates).

## The score gets its own page (2026-08-30)

- [x] `WEB-021` `DONE` The result moved out of the exam shell to `/results/{attemptId}`. It had been appended under the finished paper, so a candidate read their band with the countdown still above it and the Reading passage or the Listening player still below — the test appeared to be running while its own result was displayed. `ResultPage` loads the attempt itself, so a result has a URL, survives a refresh, and is what `Your tests` links to. Reopening a finished attempt redirects there instead of restoring the workspace. A full test keeps the shell until its last section is finished, because the session still has to be advanced; finishing it lands on the last section's result.
- [x] `SEC-006` `DONE` The SPA now sends the candidate token on every call that touches an attempt. It was only sending it on the two create calls, so for a signed-in candidate `start`, `resume`, `answers/batch`, `submit`, the report and the PDF all answered **404** — `SEC-003` locked ownership on the server without the frontend being threaded through. Measured against the running stack before and after: create 200, then start/resume/submit 404 without the token and 200 with it. The whole signed-in exam flow was unusable; anonymous sittings were unaffected, which is why it went unnoticed.
- The PDF download had to change shape for the same reason: the file endpoint is behind the ownership check and an `<a href>` cannot carry a header, so the file is fetched with the token and handed to the link as a blob, revoked on unmount.
- [x] `WEB-022` `DONE` A signed-in candidate's paper carried the name "Anonymous". The launcher displays their account name but the attempt was created from the walk-in text box, which is locked and empty for them. The account name now wins over the box.
- Verified in the browser against the Docker stack: registered through the SPA, sat a Reading test, answered, submitted; landed on `/results/{id}` with the band, the outcomes, no timer and no passage; the topbar showed the real name; the PDF button produced a `blob:` link; reloading `/` with the finished attempt in local storage redirected to its result rather than reopening the paper. `tsc -b`, `npm run lint`, `npm test` (30) and `npm run build` pass. No backend change.

## Google sign-in and frontend gaps (2026-08-30)

- [x] `AUTH-001` `DONE` Candidates can sign in with Google. `GoogleIdentityVerifier` checks the id token's signature against Google's published keys (cached, refetched once on an unknown `kid` because Google rotates), that the audience is this deployment's client id, that the issuer is Google, that it has not expired, and that the email is verified. The audience check is the one that matters: a token Google issued for any other site is perfectly valid and would otherwise sign its bearer in here as whoever it names. `POST /api/candidates/auth/google` and `GET /api/candidates/auth/providers`; the Google endpoint joins login and register in the tight sign-in rate window.
- Accounts match on Google's `sub` first and the verified email only as a fallback. The fallback links an account someone first made with a password to the Google identity for the same address; the reverse order would be wrong, because an email can be given up and reassigned at the provider and matching on it alone hands the new holder the old account. `V602` makes `password_hash` nullable — an account made through Google has none, and password sign-in for it fails on the same branch as a wrong password — and adds `google_subject` with a partial unique index.
- With `GOOGLE_OAUTH_CLIENT_ID` unset the feature is off end to end: the SPA is told so, draws nothing, and never loads Google's script; the endpoint refuses every token because there is no audience to check against. This is a supported configuration, not a broken one.
- The SPA's CSP had to widen for it: script from `accounts.google.com/gsi/client`, a frame from the same origin, avatars from `lh3.googleusercontent.com`. Verified against the running stack that the button renders and that no CSP violation is logged — the only console errors with a probe client id were Google's own "origin is not allowed for the given client ID", which is what a fake id is supposed to produce.
- Recorded decision: `docs/requirements/13-out-of-scope.md` lists social login as outside the MVP. The operator has asked for it, so that line is now out of date, as are the entries for candidate accounts, PDF generation, IndexedDB replay and the admin authoring UI, all of which were built.
- [x] `WEB-023` `DONE` An `Expired` attempt gets a "See result" link in Your tests. Running out of time is how most people end a section and the paper is marked exactly the same way, so it always had a result; only `Submitted` was offered one.
- [x] `WEB-024` `DONE` The admin header links to Exams. It had links to Marking, Users and the account, and no way back to the exam list except the browser's back button or typing the URL.
- [x] `WEB-025` `DONE` The marking queue draws 25 sittings and grows on request. It is still not paged on the server — the filters run over resolved candidate and exam names, so the query has to see every row — but a term of papers no longer lands on screen at once.
- Verified: full backend reactor build green, 0 failures; `CandidateAccountPostgreSqlIntegrationTests` 11 -> 14, pinning that an `alg: none` token, a non-JWT string and an empty credential are all refused and sign nobody in. Frontend `tsc -b`, `npm run lint`, `npm test` (30) and `npm run build` pass. Migration `V602` applied to the running stack and both column changes confirmed in `information_schema`.

## Exam editing, media upload, admin tests, Inspera alignment (2026-08-30)

- [x] `CAT-010` `DONE` A draft can be edited. `V102` adds `exam_versions.source_json` and import records what it was given, because nothing could reconstruct it afterwards: source ids are hashed into the stored UUIDs by `DeterministicId` and a hash has no inverse. `GET`/`PUT .../versions/{id}/source` read it back and replace the draft **in place** — same version id, same version number, so unchanged parts of the source keep their derived ids. Changing the source's own `id` is refused: the version id derives from it, so rebuilding would abandon the draft rather than edit it. Published versions stay immutable. Versions imported before the column existed say so rather than opening an empty editor.
- [x] `CAT-011` `DONE` Audio and figures upload from the exam form. `POST /api/admin/media` writes into the directory the web tier serves `/media/` from — read-write for the API, read-only for nginx. The stored name is derived from the upload and never taken from it, which is both the path-traversal defence and what stops two editors' `part1.mp3` overwriting each other. Verified by attempting a traversal: `../../../../etc/cron.d/evil.mp3` became `etc-cron-d-evil-<random>.mp3` inside the media directory.
- [x] `TEST-002` `DONE` The admin console has tests: 40 of them, over the source-format validation the exam form runs on, the annotation anchoring, the band descriptors, `adminFetch` (including that it leaves the Content-Type alone for a multipart body) and the question navigation bar. The SPA suite went 30 -> 70.
- [x] `WEB-026` `DONE` Two gaps against the real computer-delivered interface, checked against how it is documented to behave rather than guessed: Previous/Next controls in the question bar, and text size and colours grouped behind one Settings control instead of two bare dropdowns in the top bar.
- Three bugs found by running it, each of which would have shipped:
  - nginx caps a request body at 1 MB by default, so **every** Listening recording was refused before reaching the API, with an HTML error page the console cannot parse. `client_max_body_size` is now set to match Spring's multipart limit.
  - The mounted media directory belongs to the operator on the host while the API container runs as uid 10001, so uploads failed with a bare path in the message. The message now names the cause and the fix, and the requirement is documented.
  - `CatalogContentHashCompatibilityTests` builds its schema from a .NET-era fixture with Flyway disabled, so a new mapped column broke its context. The fixture carries `source_json` as null now, which is also exactly what a version imported before `V102` looks like.
- Verified: full backend reactor build green, 146 tests across modules, 0 failures. Frontend `tsc -b`, `npm run lint`, 70 tests and `npm run build` pass. Against the running stack: a 13 MB Cambridge recording uploaded and immediately served as `audio/mpeg`; an exam imported, its source read back, edited, saved in place with the same version id and one more question, and the change confirmed in the admin projection.

## Autosave recovery tests, and what blocks the Listening content (2026-08-30)

- [x] `TEST-003` `DONE` The autosave and IndexedDB replay path is pinned by 21 tests, the part of the SPA that decides whether a candidate's answers survive a dropped connection and the last thing still checked only by hand. The decision itself — which queued batches replay, which are dropped, which belong to another tab — was extracted into `src/attemptRecovery.ts` as `planReplay`/`restoredStateFrom`, because inside the component it could not be tested at all. `App.tsx` now calls them, so the tested code is the code that runs.
- What the tests pin, all of it behaviour that silently loses work when wrong: a batch at exactly `lastAcceptedSequence` counts as accepted, not pending; batches replay oldest first whatever order storage returns them in, since a later batch is meant to overwrite an earlier one; another client's batches are never touched, because that tab is still responsible for them and replaying here would resurrect answers this tab may have changed; a cleared answer travels as an empty string rather than an absent key, so deselecting survives; and the storage key of attempt + client + sequence keeps two tabs' batches at the same sequence apart while letting a re-save of the same batch overwrite rather than duplicate. `fake-indexeddb` was added as a dev dependency so the real storage module is exercised rather than a stand-in.
- Verified beyond the suite: against the running stack, an answer given with `/answers/batch` failing was left queued in IndexedDB with the console reading "Offline - changes not saved"; reloading restored it to the screen, transmitted it, and cleared it from storage, with the console back to "All changes saved".
- **Cambridge 16 Listening Tests 2-4 cannot be built, and the note saying otherwise was wrong.** The audio for all four tests and the audioscripts for all four are on disk. The answer keys are only half usable, which a first pass over this got wrong: the two-column key layout collapsed in OCR, so word answers survive and letter answers do not. Checked against Test 1, which is built and therefore known — page 122 gives Part 1 as `egg, tower, car, animals, bridge, movie/film, decorate, Wednesdays, Fradstone, parking`, exactly right, and Part 2 as `>-WNAONOTADW?FSO` against a true key of `C A B C H C G B I A`. Pages 8-32 and 98-143 were OCR'd; pages 33-97, which hold Tests 2-4, never were. The question papers are not: only Test 1 was ever OCR'd, and no Cambridge 16 PDF remains to take the missing pages from. Building them would mean writing the questions and calling them Cambridge 16. `ocr-cam20` holds two Listening question papers and matching audio, but no Listening answer keys. See the corrected item 1 in `active-context.md`.

## Password reset (2026-08-30)

- [x] `AUTH-002` `DONE` A candidate who has forgotten their password can reset it by email. `V603` adds `candidate.password_resets`; the token is 32 random bytes, emailed once and stored only as a SHA-256 hash, because that table is a list of ways into accounts and reading it must not be enough to use one. Single use, one hour, and a new request retires any earlier link so a message sent to an address since lost cannot still be used. Completing a reset goes through `Candidate.changePassword`, which bumps the token version, so every open session ends — verified, not assumed: a session that answered 200 before the reset answered 401 after it.
- Requesting a link answers 202 for every address, with an identical body. Saying "no such account" would turn the endpoint into a way to enumerate the roll, which is the usual mistake in this flow; there is a test comparing the two responses byte for byte, and the SPA repeats the same wording for the same reason.
- Off unless `PASSWORD_RESET_ENABLED`, `SMTP_HOST`, `PASSWORD_RESET_SITE_URL` and `PASSWORD_RESET_FROM` are all set. That is a supported state, on the same footing as Google sign-in: a reset flow that cannot send the email is worse than none, because it tells a candidate to check an inbox that will stay empty.
- One bug found by running it: `SMTP_AUTH` and `SMTP_STARTTLS` were read by the application but never passed through compose, so `mail.smtp.auth` stayed at its default and JavaMail refused to connect to a relay wanting no login — "failed to connect, no password specified?". Both are passed now and documented, since a relay on the operator's own network is the case that hits it.
- Verified end to end against the running stack through a local SMTP sink: register, sign in, request a link, capture the email, reset with the token (204), reuse the same token (400, "no longer valid"), sign in with the old password (401) and with the new one (200). Backend 71 tests in the api module, 0 failures; `CandidateAccountPostgreSqlIntegrationTests` 14 -> 18. Frontend 91 tests, tsc, lint, build.

## A second Listening test (2026-08-30)

- [x] `CONTENT-002` `DONE` `AI-LISTENING-B8-001` is published: four parts, forty questions, four real recordings, from the CC BY 4.0 IELTS AI Dataset the Reading drafts already came from. This is the answer to "more Listening content" that Cambridge 16 could not give — its Tests 2-4 question papers were never OCR'd and no source remains — and it needs no licence discussion at all.
- Built by `~/ielts-content/exams/build_listening_dataset.py`, which restructures the dataset manifest into the platform's source format. Two renames, neither a change of meaning: `sentence-completion` is what this platform calls `short-answer`, and multiple-choice options arrive as "A. Some text" strings and become `{id, text}` pairs. The four recordings went in through `POST /api/admin/media`, which is the first real use of that endpoint for content rather than a probe.
- Verified end to end against the running stack: imported with all forty answer keys present and none missing, published, listed in the candidate library, and sat — the attempt snapshot carried four distinct audio URLs, **no accepted answers anywhere in it**, and grading returned 1 of 40 for the one question answered. In the browser the exam opens with four part tabs, forty question tiles, and the audio element reaching `readyState 4` on a 325-second recording.
- The dataset's other Listening set has a full question paper but only one of its four recordings, so it is left unbuilt rather than published half-silent.

## Speaking, as practice (2026-08-30)

- [x] `CONTENT-003` `DONE` Speaking exists, and the launcher tile no longer says "Soon" for something that was not coming. It is practice rather than an examination — nothing recorded, nothing marked, which stays out of scope — so a set holds the prompts an examiner would put and the clock they would put them against. `CAM20-SPEAKING-02` and `-03` are published, each with the three stages: four interview questions, the Part 2 cue card, six discussion questions.
- `ExamSectionType.SPEAKING` and `QuestionType.SPEAKING_PROMPT` were the only model additions. A prompt carries no accepted answers, and that absence is the whole mechanism: the grader already treats a key-less question as pending-manual and keeps it out of the objective count, and only an Essay is ever queued for marking, so neither needed a special case. Publication validation exempts `SpeakingPrompt` beside `Essay`; every other type must still carry a key.
- The Part 2 clock reads from elapsed wall-clock time rather than counted interval ticks, so a backgrounded tab cannot quietly hand the candidate extra seconds. The preparation minute rolls straight into the two-minute turn, as it does in the room.
- Three things found by running it, each a guard written when Speaking did not exist: the launcher named the three startable skills explicitly, `startExam` returned silently for anything else, and publication demanded a key. All three were correct at the time and all three had to go.
- The OCR extractor was wrong twice and both were caught by reading its output rather than trusting it: it dropped any question the OCR had wrapped across two lines, which is exactly the longest Part 3 questions, and it glued the "Please answer the questions 1-6" heading onto the first question. Set 2 gained its sixth Part 3 question as a result; Set 3 was already right, which the importer reported as a duplicate rather than stacking a version.
- Verified in the browser: the Speaking tile starts, three part tabs render, the cue card shows its topic and four bullets, and the clock counts down from 3:00, pauses without drifting, and resumes.
- Submit is hidden for a Speaking section. Nothing is answered, so a submitted set comes back as a report of nought out of nought — checked, and it degrades without crashing, but showing a candidate that is worse than not offering the button. Exit is the way out of a practice session.

## Classroom (design recorded 2026-08-30, not built)

The decision is in `.agent/architecture.md` under Service Boundaries → Classroom. These are the
steps it breaks into; the product is useful to a teacher from `CLASS-003` onwards, and nothing
before `CLASS-004` may be built on the staff-sees-everything shortcut in
`ReportController.mayNotSee`, because taking that back out later is harder than not leaning on it.

- [x] `CLASS-000` `DONE` Record the boundary decision before writing code, per the review trigger in
  `.agent/constraints.md`: what the module owns, teacher as a third role rather than a rename,
  assignment rather than ownership of exams, no class id on an attempt, and what is deliberately
  left out.
- [x] `CLASS-001` `DONE` Classroom module: schema `classroom` in the `V7xx` range, a class with a
  join code and an owning teacher, and membership. Nothing else in this step.
- [x] `CLASS-002` `DONE` Assignment of an exam version to a class, and "my classes" in the candidate
  SPA beside the public library rather than instead of it.
- [x] `CLASS-003` `DONE` Teacher view: who in my class sat what, and the band. Reads the existing
  report model; adds no new scoring.
- [x] `CLASS-004` `DONE` `ClassroomMembership` contract, and `ReportController.mayNotSee` plus the
  Writing marking queue narrowed from "any staff" to "the attempt's owner, an administrator, or a
  teacher of a class this student is in". Touches Report and Scoring.
- [x] `CLASS-005` `DONE` `TEACHER(3)` in `AdminRole`, and the console policies that go with it.
- [x] `CLASS-006` `DONE` Teacher-authored content, scoped (2026-09-13; local): the existing import flow plus a visibility
  flag on the exam, at which point the candidate library stops being one list for everyone.

### What building it turned up (2026-08-30)

- The console's own token parser rejected any role that was not Admin or Editor, so a Teacher could
  sign in and then be treated as having no session at all. Adding a role to the backend was half the
  change; the SPA had a matching list and it had to be widened with it.
- Assignment reads the **public** catalog rather than the console's exam list. A teacher is not an
  editor and has no rights to `/api/admin/catalog/exams`; the public endpoint is also the correct
  data, because it lists exactly the published versions a student could be set.
- `report.attempt_reports` had no getters for the band or the counts — the candidate's own result
  page is rendered from `result_json`. A register lists many reports at once, so the four headline
  fields got accessors and nothing else did: which questions a student got wrong belongs to the
  student.
- The register needs candidates-to-attempts, and `AttemptCandidateDirectory` answers the opposite
  direction because a marking queue starts from submissions. `CandidateAttemptDirectory` is the
  other way round, and the two are separate for the reason the second one exists: asking the
  register's question through the queue's contract would list every attempt in the database.

## A full sitting, and the guessable class code (2026-08-30)

- [x] `CONTENT-004` `DONE` `CAM-FULL-TEST-01` publishes the Cambridge 16 Listening paper, the first
  Cambridge Reading paper and a Writing Task 2 under one exam code — 81 questions across three
  sections. The Full test tab had been shipping with nothing in it but the four-question seed demo,
  because every imported exam held a single section; nothing was missing except an exam that carried
  more than one. Writing is Task 2 only and `docs/content-attribution.md` says why: a Task 1 without
  its chart asks a candidate to describe something they cannot see.
- [x] `SEC-001` `DONE` `/api/classes/join` moved from the public allowance to the sign-in window.
  Forty guesses in a row had come back 400 with no 429 among them. The code space is a billion, but
  the guesser wants any class rather than one, so the search shortens in proportion to how many
  exist — a few hundred classes made it a day or two of guessing at 1200 a minute.
- [x] `PERF-001` `DONE` A teacher's marking queue is now a query about their students rather than a
  filter over every essay in the deployment. The narrowing had landed post-projection because a
  submission carries an attempt id and no candidate; asking Attempt which attempts those students
  sat turns it back into a query.
- [x] `ADM-008` `DONE` Staff addresses are shown as typed, matching the candidate fix. It matters
  more here: `currentMarker()` writes the address into `scoring.writing_submissions`, so every essay
  marked before this records the marker in capitals. Those rows are left as they are.
- [x] `A11Y-001` `DONE` An axe scan at WCAG 2.1 AA over five screens, in CI. NFR-A11Y-001 and -002
  were Must requirements held up entirely by hand, and the scan found two things hands had missed:
  the pane resizer is a focusable `role="separator"`, which is a window splitter and must carry
  `aria-valuenow` - without it a screen reader announces a control with no value while the arrow
  keys move something the listener cannot hear move - and three greys failed contrast, worst at
  2.12 against a required 3.0. Both fixed rather than waived.
- [x] `OPS-001` `DONE` The outbox dispatcher counts what it does. It had no metric at all, which made the
  scariest failure in the system the quietest: dispatch stopping raises no error a candidate can see, their
  paper is submitted and the result page simply never fills in. Three counters — dispatched, failed,
  dead-lettered — and the two alerts that watch them.
- [x] `CAT-009` `DONE` An exam can be renamed, and its code moved with it. There was no way to do
  this at all, which sounds small: the library is ordered by code, so the four-question demo sat
  above every real paper on every tab and nothing could move it. Admin only, because the code is
  what a re-import matches on. Versions are untouched - same id, same content hash, pinned by a test.
- [x] `CAT-010` `DONE` The seeder finds its exam by id rather than by code, which the rename
  immediately proved necessary: renamed, the lookup found nothing, and every subsequent start tried
  to insert a second row under the same primary key and threw a constraint violation. Found by
  doing it, not by reading it. The e2e specs and the smoke suite learned the same lesson and now
  locate the seeded exam by its id too.

### Where CLASS-006 was left (2026-08-30)

Started and backed out rather than left half-built. The shape is settled and is in
`.agent/architecture.md`: a `visibility` column on `catalog.exams` (`Public`, the default and what
every existing exam is, or `Classes`), a candidate library read that stops being one list for
everyone, and a contract from Classroom answering which exam versions a given candidate's classes
have been assigned. Two files existed - the migration and the enum - and were removed, because a
migration adding a column nothing reads is worse than no migration at all.

The open question underneath it is not technical: whether a Teacher may import and publish content
at all. Publication is the validation gate and an Admin action today, and a teacher publishing a
paper that turns out to be `Public` is the mistake the whole feature has to make impossible.


## Deployed, on a tailnet (2026-08-31)

- [x] `OPS-002` `DONE` The platform is deployed. `infra/compose/compose.tailscale.yaml` is the
  prod stack with Caddy removed and one port published — `127.0.0.1:8095` — with
  `tailscale serve` terminating TLS on the host. A sidecar container was considered and
  rejected: it needs `/dev/net/tun` and `NET_ADMIN` and its state has to survive a recreate,
  while the daemon already runs on the host for the machine's own sake.
- [x] `OPS-003` `DONE` The choice of tailnet over public domain is a licensing decision, not a
  technical one, and is written down as such in the runbook and the README. `SecurityConfig`
  leaves every path `permitAll()` and `CatalogController` carries no `@PreAuthorize` — correctly,
  because a candidate sits a paper without an account — and `location /media/` is static. On a
  public URL that hands the Cambridge passages, the question text and the recordings to anyone
  who finds them. The perimeter is the only thing enforcing what `content-attribution.md`
  records, so the perimeter had to be real before anything was served.
- [x] `OPS-004` `DONE` Only the `catalog` schema was carried from the dev stack — 19 exams, 23
  versions, 613 questions. Deliberately not the rest: the dev database holds 40 test candidates,
  194 smoke-test attempts, and administrator accounts seeded with `local-admin-password`, which
  `compose.yaml` puts in git. A `pg_dump` of the whole database would have restored all of it and
  replaced the generated administrator with a public one without saying so.
  `flyway_schema_history` was diffed on both sides first — 17 migrations, identical — because a
  schema-only dump does not fit a schema Flyway built to a different version.
- [x] `OPS-005` `DONE` Three things the deployment turned up rather than the code. The
  `ADMIN_SEED_EMAIL` in `.env.prod` was still `admin@FILL-ME.example.org` and the stack had
  seeded an administrator under it, because that variable is in the file's "generated" section
  and had escaped the FILL-ME audit. `infra/compose/backups/` was untracked and *unignored* —
  plain SQL holding every exam and every result, one `git add -A` from a commit. And the host
  runs an unrelated nginx on `0.0.0.0:80`/`:443`, which is not this stack's but is worth knowing
  about on a machine now hosting something private.
- [x] `DOC-001` `DONE` `docs/content-attribution.md` was audited against the live catalogue and
  had been describing about half of it. It named `CAM-READING-TEST-01..03` where the catalogue
  holds `..08`, and said nothing about `CAM-WRITING-T2-01..04`. Both now have sections, and
  Reading 4-8 records honestly that its provenance is *weaker* than tests 1-3: those came from
  books the operator can name, these from collected PDFs whose edition and publisher are written
  down nowhere. The page ends with a check against the live catalogue so the next gap is visible
  rather than inferred.

### Not done, and known

- ~~`tailscale serve` not configured~~ — done 2026-09-04. `https://ielts.taile07cc0.ts.net/`
  answers over both tailnet addresses with a certificate for that name; SPA, `/api/catalog`,
  `/media/` and `/admin` all verified, and the `X-Robots-Tag` header arrives intact through the
  proxy. Getting there needed the fix below.
- **A test left to run out of time has not been checked on this deployment.** The dev stack
  proves the behaviour; this one has not been asked. It is the check the previous pass's
  redeploy note asked for, and it is still open.
- The tailnet free tier is about three users. A class needs the public-domain stack with an
  access gate in front of it, which reopens the licensing question rather than inheriting it.
- Backups are written to the same disk as the volume they protect. That covers a bad migration
  and does not cover the disk.

## The host's nginx was silently eating the tailnet URL (2026-09-04)

- [x] `OPS-006` `DONE` The `sudo tailscale serve --bg 8095` in the runbook reported success,
  `tailscale serve status` showed the proxy, and the tailnet URL served **a different site
  entirely** — an unrelated app behind a certificate issued for the host's public IP. The
  host's system nginx (`/etc/nginx/sites-available/bpi-ip`) had `listen 443 default_server` on
  the wildcard, which claims `:443` on every interface including `tailscale0`, so the kernel
  never gave tailscaled the connection. Nothing warns: from tailscaled's side the config is
  fine. The previous pass had noted that nginx as "not this stack's but worth knowing about";
  it was in fact the thing standing between the stack and being reachable.
- [x] `OPS-007` `DONE` Fixed by binding that server to the four addresses it actually serves
  instead of the wildcard, which leaves it answering identically — verified on the public v4,
  the public v6 and both loopbacks, before and after. **A reload does not apply it.** nginx
  holds the old wildcard socket, every new bind fails `Address already in use`, and it keeps
  the old config while continuing to serve, so `systemctl reload` looks like it worked. Only
  `/var/log/nginx/error.log` says otherwise. `systemctl restart` is required, and the trade is
  that a change of public IP now stops nginx rather than being silently absorbed.
- [x] `OPS-008` `DONE` Two documentation bugs the deploy exposed rather than the code. Every
  `docker compose` command against either production file needs `--env-file`, including `ps` —
  the `${VAR:?}` guards run before compose parses the subcommand, so a bare `ps` fails on a
  missing password. The restore runbook and the README both printed commands without it. And
  `.env.prod.example` had never gained `IELTS_LOOPBACK_PORT`, so a fresh copy could not
  configure the stack that actually runs.

### Still not done

- **A test left to run out of time has not been checked on this deployment.** Unchanged from
  the previous pass. The dev stack proves the behaviour; this one has not been asked.
- This node runs `--accept-dns=false`, so the host cannot resolve its own tailnet name even
  though every other device can. Testing from here needs `curl --resolve`. Harmless, but it
  looks exactly like an outage the first time.


## UI/UX and performance improvements (2026-09-11; local source only)

- [x] `UX-20260911-01` Library search, signed-in progress filters, same-session Full completion,
  accurate Writing/duration labels, history resume and full-session refresh/reconnect recovery.
- [x] `UX-20260911-02` Listening readiness before timed attempt creation; buffering/play rejection
  feedback; no reload retry that bypasses progressed audio's non-replay/non-seek policy.
- [x] `UX-20260911-03` Accessible submission counts/review, focus trap/restoration and busy behavior;
  static reduced-motion timer warnings; retryable result errors and attempt-keyed review state.
- [x] `PERF-20260911-01` Countdown separated from workspace rendering. Autosave retains full snapshots,
  debounces 700 ms, caps continuous-edit scheduling at 5 s, shortens before the corrected deadline,
  and never calls an older acknowledgment the newest edit. IndexedDB failures and failed server
  sync are distinct; late expiry responses cannot reopen an exited attempt.
- [x] `PERF-20260911-02` Immutable content-hashed JS/CSS caching with HTML revalidation, missing-asset
  404s and preserved security headers. Disposable nginx header smoke passes.
- [x] `PERF-20260911-03` Server-paged complete Writing sittings, teacher-scoped complete exam facets,
  page/filter/race handling; Redis duplicate/stale ACK reflects buffered acceptance and durability.
  Full Maven `verify` passes: 217 fresh tests, zero failures/errors/skips; API JAR packaged.
- [x] `TEST-20260911-01` Realistic full-snapshot load workloads, payload regression tests and disposable
  target attestation in the load workflow. This does **not** close `REL-003`: no representative
  classroom k6 measurement was made in this session.
- [x] `DOC-20260911-01` Root/frontend README, architecture, UI rules, active context, this checklist,
  tests guide and `docs/ui-performance-improvements.md` updated with source/deployment boundaries.

Final aggregate verification: **217 backend tests, 154 frontend tests, 5 Chromium browser tests,
6 load-payload tests**, frontend/E2E typechecks, lint, Maven/Vite builds, nginx header smoke and
`git diff --check` passed. Commands, timeout rerun details and remaining gaps are recorded in
`docs/ui-performance-improvements.md`. Historical test
counts and deployment evidence above remain historical; they are not evidence for this source build.


## GitHub handoff (2026-09-11)

- [x] `GIT-20260911-01` Reviewed the verified source/tests/docs for delivery to `origin/main`;
  authenticated fetch succeeded and confirmed no remote divergence. No application/API/schema
  change was introduced during publication preparation. The unrelated `library-current.png`
  remains local; generated files, logs and credentials are excluded from the commit.
- Verification for this Git-only step: `git diff --check`, staged-file/content review, then
  compare the pushed commit with `git ls-remote origin refs/heads/main`. Prior code-test evidence
  remains in the UI/performance record; GitHub CI status is separate from local test success.


## Admin access diagnostic (2026-09-12)

- [x] `OPS-ADMIN-LOGIN-001` Configured credential matches stored active-account hash;
  local login and authenticated marking-page read pass, and real public Chromium
  login reaches `/admin` (HTTP 200). No password/account/configuration edits made.


## Entry UI/UX polish and rollout (2026-09-12)

- [x] `UX-ENTRY-001` DESIGN.md, responsive library cards/codes/count/reset, account placement,
  signed-in shortcuts, scoped portal palette and visible keyboard focus.
- [x] `UX-ENTRY-002` Staff sign-in hierarchy, exact-value password visibility, mobile form first,
  current navigation and signed-out logout removal.
- [x] `UX-ENTRY-003` Full status scoped to actual sessions; MarkingPage no-op search guard
  fixes previously recorded pagination race, with red/green regression evidence.
- [x] `TEST-ENTRY-001` Final 179 unit tests, lint, build, E2E typecheck and eight preview
  browser tests passed, plus eight post-deploy public-domain checks with mocked APIs;
  screenshots/axe/mobile/theme checks in `docs/entry-ui-polish.md`.
- [x] `DEPLOY-ENTRY-001` Web image de3e482693ff deployed; public/loopback release assets match,
  Healthy and 18 exams; API/data/backup containers unchanged, rollback image retained.
- [x] `GIT-ENTRY-001` Reviewed deployed Reading and entry UI source/tests/docs for the
  user-requested GitHub handoff. Authenticated fetch confirms no divergence; exclude
  local screenshot/runtime artifacts/secrets. Verify publication by comparing HEAD
  with `git ls-remote origin refs/heads/main`; CI outcome is separate from local checks.

## Shared class workspace (2026-09-13; local implementation)

- [x] `CLASS-WORKSPACE-PLAN` Approved scope/role matrix and compatibility decisions recorded in
  `docs/class-workspace.md`, `.agent/architecture.md`, `DESIGN.md`; no production deployment.
- [x] `CLASS-WORKSPACE-MEMBERS` Typed Owner/Teacher/Student roles; hashed single-use invitations,
  preview/explicit acceptance/revocation, concurrent acceptance protection, per-class results.
  V702 preserves prior namespaces/assignments and nullable legacy staff-owner compatibility.
  Current archived-class teachers retain review access, while starts/mutations stay blocked.
- [x] `CLASS-WORKSPACE-CATALOG` V103 Class/Public visibility, private import/edit/publication,
  Admin-only public moderation, content-only copy, public/other-class overwrite protection,
  private read/start/advance gates, immutable published versions. Canonical JSON revisions pass
  consecutive-save/read tests; rejected mixed answer-key updates have no partial persistence.
- [x] `CLASS-WORKSPACE-UI` `/classes` with task-first tabs and explicit roles/session context,
  invitation flow, available-skill starts, editor, scoped reports/marking/annotations and separate
  Admin moderation. Mobile/keyboard/focus/contrast/long invitation links verified with Chromium.
- [x] `CLASS-WORKSPACE-UI-SHARED-TOOLS` Existing ImportPage/MarkingPage/EssayAnnotator reused through
  injected adapters; legacy admin defaults preserved. No dependencies or replacement exam engine.
- [x] `CLASS-WORKSPACE-VERIFY` 243 fresh backend tests across final reactor results + targeted
  repaired-fixture/migration rerun, 0 failures/errors; `./mvnw -DskipTests package` succeeds.
  Frontend `npm test -- --maxWorkers=1`: 204 tests; lint/build pass. E2E typecheck and 5 preview
  Chromium tests pass (mocked API, actual backend separately tested with PostgreSQL). Read-only
  reviewer accepted fixes. See `docs/class-workspace.md` for command/evidence details.


## Class workspace release (2026-09-14)

- [x] `GIT-CLASS-WORKSPACE` Application commit `35fbe0b` pushed to `origin/main`, exact remote
  ref verified; screenshot, secrets and runtime artifacts excluded. Documentation-only follow-up
  records the deployment outcome without changing the application revision.
- [x] `DEPLOY-CLASS-WORKSPACE` API `8367ecefb230` and web `ab82756967c1` built from committed
  archive and deployed together; V103/V702 succeed, old images and validated database backup
  retained. PostgreSQL/Redis/backup not restarted, published content hashes preserved.
- [x] `VERIFY-CLASS-RELEASE` Fresh full Maven verify: 243 tests pass; frontend 204 tests,
  lint/build, browser typecheck and 5 public Chromium mocked-API tests pass. Separate real
  public browser/API checks: Healthy, 18 papers unchanged, signed-in class/moderation reads,
  anonymous 401, SPA routes and 7 exact JS/CSS asset matches. No production fixtures created.
  Commands, deployment provenance, Cloudflare HTML behavior and recovery limits are recorded in
  `docs/runbooks/deploy-class-workspace-20260914.md`.


## Classes portal visual alignment (2026-09-14; local)

- [x] `UI-CLASSES-PORTAL` Shared main-library header/account/layout/tokens; workspace gradient,
  separate cyan palette, pill controls and heavy shadows removed. Shared authoring controls
  retain behavior with workspace-scoped portal skin and narrow mobile field grids.
- [x] `TEST-CLASSES-PORTAL` Baseline22, new header red→green23, final205 unit tests pass;
  lint/build and E2E typecheck pass. Nine Chromium tests pass including computed-style parity,
  mobile320/390, role/invite flow and existing axe; screenshots visually inspected, reviewer
  accepted. No API/database/auth/exam changes, commit/push or deployment in this pass.
  Evidence and exact commands: `docs/classes-portal-ui.md`.


## Classes portal web release (2026-09-14)

- [x] `GIT-CLASSES-PORTAL` Source commit d4ac349 pushed to origin/main; exact remote verified.
  Secret/runtime/screenshot files excluded; documentation-only follow-up records release evidence.
- [x] `DEPLOY-CLASSES-PORTAL` Web-only image611598869209 built from committed archive and deployed;
  old web tagged rollback-classes-ui-20260914. API/PostgreSQL/Redis/backup unchanged, no migration.
- [x] `VERIFY-CLASSES-PUBLIC` Fresh205 tests/lint/build/typecheck and9 public Chromium UI tests
  pass. Real-browser smoke confirms new classes UI, Healthy,18 papers, anonymous401 and7 exact
  assets; no production fixtures created. Details: `docs/classes-portal-ui.md`.
