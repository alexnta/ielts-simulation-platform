# Active Context

## Current State

- Memory layer: initialized and current.
- Application source: Catalog, Attempt (with Redis write-behind), Scoring, Report, and Admin modules are implemented; SPA covers Listening, Reading, Writing, post-submit results, and the admin console.
- Workspace baseline: Git repository, `backend/backend.slnx`, one .NET API host with bounded modules, React SPA, local dependency compose plus a full-stack Docker compose profile, and CI workflow.
- Current phase: Phases 3/4/4A complete; Phase 5 hardening partially complete (REL-001/004/006 done, REL-003/005/007/008 remain).
- Current sprint: post-scoring polish, load testing, and Writing evaluation.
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

Implemented the scoring/report slice end to end: shared polling outbox dispatcher (PLAT-014), Scoring module with idempotent inbox, objective graders, provisional band V1, `AttemptGraded` outbox; Report read model, JSON endpoint, async PDF worker with status endpoints; SPA result view with band disclaimer. Rewrote the draft importer to split table-completion blanks into per-blank questions with a shared skeleton, derive matching options from word banks, and build summary word-bank questions; all three CC BY drafts imported, validated, and published as new immutable versions. Added matching/table/summary renderers with keyboard paths, activated the Listening tab with a policy-aware audio controller and placeholder asset, added Redis write-behind buffering with a flush worker (submit-time flush included), correlation-ID middleware, opt-in OpenTelemetry, race/recovery integration tests, a11y baseline, and a full-stack Docker compose (api+web+postgres+redis) verified end to end through the nginx edge.

## Next Session Startup

1. Verify the WSL Docker full stack once more after any pull (`docker compose -f infra/compose/compose.yaml up -d --build`), then walk the browser flow: launcher → Reading attempt on a published draft exam → matching/table/summary questions → submit → result view → PDF download.
2. Replace the placeholder Listening audio with real practice recordings and confirm the media policy flags against product decisions.
3. Decide the Writing evaluation policy (manual review queue vs. external grader contract) and wire `PendingManual` outcomes into an admin review surface.
4. Schedule REL-003 load testing (k6/NBomber) against the Docker stack and define SLOs.
