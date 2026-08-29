# Active Context

## Current State

- Memory layer: initialized and current.
- Application source: Catalog, Attempt (with Redis write-behind), Scoring, Report, and Admin modules are implemented; SPA covers Listening, Reading, Writing, post-submit results, and the admin console.
- Workspace baseline: Git repository, `backend/backend.slnx`, one .NET API host with bounded modules, React SPA, local dependency compose plus a full-stack Docker compose profile, and CI workflow.
- Current phase: Phases 3/4/4A complete; Phase 5 hardening partially complete (REL-001/004/006 done, REL-003/005/007/008 remain).
- Current sprint: UI alignment with real CD IELTS (Inspera) done; next are Writing evaluation policy, load testing, and listening audio content.
- Last updated: 2026-08-27.

## Confirmed Baseline

- Backend is ASP.NET Core on .NET 10 LTS with C# 14; modular monolith, one API host, modules: Catalog, Attempt, Scoring, Report, Admin.
- Modules communicate through typed in-process contracts only: `ICatalogExamSnapshotProvider`, `ICatalogAnswerKeyProvider`, `IIntegrationEventConsumer`, and the shared outbox dispatcher.
- One PostgreSQL database with module-owned schemas (`catalog`, `attempt`, `scoring`, `report`, `admin`); EF Core migrations are hand-written and applied on Development/Local startup.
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
- Windows-path quirk: `Catalog:DraftImportRoot` in `appsettings.Local.json` must stay a Windows path because the API host runs under Windows dotnet.exe; WSL-style `/mnt/d` paths silently skip the import.

## Last Session Summary

Aligned the candidate SPA with the real CD IELTS (Inspera) interface, frontend-only with no backend/contract/migration changes: removed the dark right sidebar in favor of an Inspera-style fixed bottom question bar (part-grouped, answered/current/flagged states) shared by Reading/Listening/Writing; flat white top bar with centered large timer warning red at 5:00 and escalating at 2:00, plus Save/Exit/Submit and a pulsing "Audio is playing" indicator during Listening; draggable keyboard-accessible split panes for Reading and Writing with localStorage-persisted ratio; click-again/Space deselect for radio answers (empty string accepted by the mutation contract); word count moved into the Writing editor statusbar; WEB-007 highlight engine (selection → popover → mark, text-quote anchors, click/Enter removes) and notes panel, both client-only in a new `ielts-annotations` IndexedDB store surviving refresh. Practice-tool decisions recorded: no copy/paste or Ctrl+F blocking; annotations stay client-side. Verified with Playwright E2E through the Docker nginx edge (34/34 checks) plus lint/build/tsc. Docker full stack (`ielts-fullstack`) was rebuilt and left running.

## Next Session Startup

### How to run (quick reference)

- Full stack in Docker (WSL): `docker compose -f infra/compose/compose.yaml -p ielts-fullstack up -d --build` → SPA http://localhost:8090 (nginx proxies `/api`), API http://localhost:8080, own postgres/redis containers. Stop with the same command + `down` (add `-v` to wipe data volumes). RabbitMQ only runs with `--profile deps`.
- Local dev (Windows): open `backend/backend.slnx` in Visual Studio, set `Ielts.Api` as startup, profile `Ielts.Api` (env `Local`, http://localhost:5080). Needs local PostgreSQL `ielts_db` (credentials in ignored `appsettings.Local.json`); Redis optional — without it the Attempt module falls back to the transactional PostgreSQL path. Then `cd frontend/ielts-web && npm run dev` → http://localhost:5173 (Vite proxies `/api` to 5080).
- Build servers left running after CLI builds hold DLL locks: run `dotnet build-server shutdown` (or kill `dotnet.exe`) if Visual Studio/CLI builds fail with MSB3027 file-locked errors.

### Next actions

1. Replace the placeholder Listening audio with real practice recordings and confirm the media policy flags against product decisions.
2. Decide the Writing evaluation policy (manual review queue vs. external grader contract) and wire `PendingManual` outcomes into an admin review surface.
3. Schedule REL-003 load testing (k6/NBomber) against the Docker stack and define SLOs.
4. Optional UI polish: visual diff against reference Inspera screenshots (screenshots from this session are in `/tmp/opencode/ui-verify/`), radio-deselect audit for table/summary renderers, and a keyboard-only navigation pass over the bottom bar.
