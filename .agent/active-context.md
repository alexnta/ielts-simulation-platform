# Active Context

## Current State

- Memory layer: initialized and current.
- Application source: Catalog, Attempt (with Redis write-behind), Scoring, Report, and Admin modules are implemented; SPA covers Listening, Reading, Writing, post-submit results, and the admin console.
- Workspace baseline: Git repository, `backend-java/` Maven multi-module backend, React SPA, full-stack Docker compose, and CI workflow. The ASP.NET Core host it was ported from has been removed.
- Current phase: Phase 6 (full skill coverage) complete; Phase 5 hardening still has REL-003/005/007/008 open.
- Current sprint: Reading, Listening and Writing all runnable end to end; next are load testing, real Listening content beyond Cambridge 16 Test 1, and candidate accounts/history.
- Last updated: 2026-08-29.

## Confirmed Baseline

- Backend is Spring Boot 4.1 on Java 25, Maven multi-module; one API host, modules: Catalog, Attempt, Scoring, Report, Admin. No module declares a dependency on another.
- Modules communicate through typed in-process contracts only: `CatalogExamSnapshotProvider`, `CatalogAnswerKeyProvider`, `IntegrationEventConsumer`, and the shared outbox dispatcher.
- One PostgreSQL database, `ielts_java_db`, with module-owned schemas (`catalog`, `attempt`, `scoring`, `report`, `admin`); Flyway applies each module's migrations on startup.
- Redis 7 is the write-behind buffer for Attempt answer mutations: per-client namespaced hash (`attempt:latest:*`), bounded mutation stream, index set, and per-attempt flush locks. PostgreSQL remains the only source of truth.
- Integration events flow Attempt submit → outbox → Scoring (inbox dedup) → `AttemptGraded` → Report read model. Band conversion V1 is provisional and must never be presented as an official IELTS score.
- Frontend is React 19/TS/Vite/Tailwind; question renderers cover TFNG, YNNG, MCQ, matching (drag/click/keyboard), table-completion, summary word-bank, gap fill, and essay editing.
- Server owns timer, attempt state, accepted answer ordering, submission, and grading.

## Decisions Pending

- Writing evaluation policy (manual-only Essay remains `PendingManual`; no band for Writing-only attempts).
- Band conversion table approval by a domain owner (V1 thresholds are provisional).
- Standard browser versus locked-down/kiosk deployment.
- Initial concurrency and latency SLOs (needed before REL-003 load testing is meaningful).

## Known Risks and Blockers

- REL-003 (load test), REL-005 (chaos scenarios), REL-007 (dashboards/alerts need a collector stack), REL-008 (staging UAT) require external tooling/environments.
- PLAT-009 JWKS rotation is deferred: single symmetric-key issuer covers the MVP Admin JWT; revisit when a second service issues tokens.
- PLAT-013/PLAT-015 (MassTransit/Protobuf) remain reserved for module extraction per AGENTS.md.
- The Listening audio asset is a 90-second silence placeholder; real recordings must replace it before any Listening release.
- Two behaviours that a Java port gets wrong by default and that are now pinned by tests: Spring Data turns `save` into a merge for an entity with an assigned id (silently overwriting another exam's rows on an id collision), and `@Transactional` does nothing when the method is called from another method of the same bean (releasing the `FOR UPDATE` row lock immediately). Both were found by comparison against the .NET host, not by reading the code.
- Four .NET behaviours the code still reproduces because stored hashes and ids depend on them: unsigned Guid ordering, `Utf8JsonWriter`'s escape set, mixed-endian `Guid.ToByteArray`, and decimal division keeping the minimal scale. All are pinned by test and explained in `docs/dotnet-compatibility.md`; the .NET host is gone, so those tests are the only thing holding the line.

## Last Session Summary

Deployed to the operator's VPS and completed full three-skill coverage.

Content: three Cambridge Reading tests (40 questions each) and Cambridge 16 Test 1 Listening
(40 questions, four real audio parts plus the site-plan figure) are imported and published.
Audio and figures are served from a host bind mount (`IELTS_MEDIA_ROOT`), so adding a recording
needs no image rebuild.

Platform: optional images on groups and questions; multi-skill import; `multiple-select`;
candidate answers widened to `string | string[]`; post-submission review that shows the
candidate's answer and a right/wrong mark but never the key; a launcher listing every exam plus
a Full test mode; Writing marking (queue, four-criteria or single band, `WritingMarked` to
Report, Task 2 weighted double); and `attempt.test_sessions` sequencing a three-skill sitting
without touching timer or submit semantics.

Four defects were found and fixed while testing: question groups displayed out of order
(ordering by `Id`) which affected all three published Reading tests; a figure missing alt text
still published because the importer defaulted the alt; the Writing mark document was stored in
PascalCase while the rest of the report is camelCase; and a Listening part rendered one audio
player per question group. A first attempt at the ordering fix used a helper EF could not
translate and returned 500 in production before being corrected.

Verification: a 20-check regression suite passes (catalog, group ordering, Reading grading
28/40, Listening grading 32/40 with audio/figure/multi-select, full-test sequencing including
the guard against skipping a live section, Writing marking in both modes with validation and
auth, and media content types). Browser checks with Playwright confirmed the marking screen,
the Inspera-style multi-select lock, one audio player per part, and the figure appearing only
on its own question group.

## Next Session Startup

### How to run (quick reference)

- Full stack in Docker (WSL): `docker compose -f infra/compose/compose.yaml -p ielts-fullstack up -d --build` → SPA http://localhost:8090 (nginx proxies `/api`), API http://localhost:8080, own postgres/redis containers. Stop with the same command + `down` (add `-v` to wipe data volumes). RabbitMQ only runs with `--profile deps`.
- Local dev: `cd backend-java && ./mvnw install -DskipTests` once, then `./mvnw -pl api spring-boot:run` (http://localhost:5081). Needs a local PostgreSQL and a JDK 21+; configuration is environment variables, defaults in `api/src/main/resources/application.yml`. Redis is optional — without it the Attempt module writes answers straight to PostgreSQL. Then `cd frontend/ielts-web && VITE_API_PROXY_TARGET=http://localhost:5081 npm run dev` → http://localhost:5173.
- Rebuilding while the jar is running corrupts the running process's classpath: stop the app, or run a copy of the jar, before `./mvnw install`.

### Next actions

1. Build the remaining Cambridge 16 Listening tests (audio for Tests 2-4 is already staged in
   `~/ielts-content/media/cam16`); Test 1 is the worked example to copy.
2. Decide on candidate accounts and score history. Attempts are still anonymous, so a learner
   loses their history when browser storage is cleared.
3. Serve the deployment over HTTPS behind a name before anyone outside the VPS uses it; the
   admin password currently crosses the network in clear text on port 8090.
4. Resolve the Cambridge licensing question in `docs/content-attribution.md` before this
   deployment is shown to anyone beyond the class.
5. REL-003 load testing and REL-007 dashboards remain open from Phase 5.
