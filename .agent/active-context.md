# Active Context

## Current State

- Memory layer: initialized.
- Application source: Catalog and first Attempt start/resume vertical slice initialized.
- Workspace baseline: Git repository, `backend/backend.slnx` solution, one .NET API host with bounded modules, React SPA, local dependency compose stack, and CI workflow exist.
- Current phase: Phase 4 - Writing, Scoring, and Reporting.
- Current sprint: Sprint 2 - Writing workspace vertical slice.
- Last updated: 2026-08-25.

## Confirmed Baseline

- Backend is ASP.NET Core on .NET 10 LTS with C# 14.
- Backend is a modular monolith with one API host and Catalog, Attempt, Scoring, and Report modules.
- Modules use one PostgreSQL database for the MVP with explicit table ownership boundaries.
- Database schema evolution is code-first with module-owned EF Core migrations.
- Local Windows PostgreSQL uses the ignored `backend/src/Api/Ielts.Api/appsettings.Local.json` configuration; credentials are not committed.
- Redis is session/cache/write-behind buffering only, not permanent attempt storage.
- MassTransit/RabbitMQ remains an optional extraction/integration path, not an in-process module dependency.
- Versioned gRPC contracts are reserved for a module extracted from the monolith; current module calls are in-process application contracts.
- Frontend is an independent React 19/TypeScript/Vite/Tailwind SPA.
- Server owns timer, attempt state, accepted answer ordering, and submission semantics.
- Local development dependencies are PostgreSQL 17, Redis 7, and RabbitMQ 4 Management via `infra/compose/compose.yaml`.

## Decisions Pending

- Allowed Listening pause/seek/replay behavior.
- Standard browser versus locked-down/kiosk deployment.
- Initial concurrency and latency SLOs.
- Legal/product scope for visual and content fidelity to reference systems.

The pending MVP choices are documented as the approved baseline in `docs/requirements/`: Academic only, anonymous candidate, Listening/Reading/Writing without Speaking, submission-only Writing evaluation, independent section timers, and PostgreSQL batch autosave before Redis buffering.

## Known Risks and Blockers

- Attempt submit, Scoring, and Report contracts and schemas still need to be materialized in code; create/start/resume binds an immutable Catalog snapshot and server deadline, and the SPA now debounces answers to the Attempt batch endpoint with monotonic sequences.
- Official-system visual/content copying requires product and legal approval.
- Browser extensions cannot be fully prevented by SPA code alone.
- Band conversion tables and Writing grading policy require domain approval.
- Backend build verification passed with Windows .NET SDK 10.0.400 via `dotnet.exe`; the original compile failures were an `Attempt` namespace/entity name collision and an analyzer error in `FirstOrDefault()` over the snapshot list.
- Frontend dependencies initially lacked native optional bindings for `oxlint` and `rolldown`; `npm install` restored them and lint/build now pass.
- Catalog version 2 seed now explicitly adds a new `ExamVersion` graph when the root exam already exists, preventing EF from treating GUID-keyed seed entities as updates and throwing `DbUpdateConcurrencyException`.
- Attempt migrations now include `DbContext` metadata and the initial migration can baseline the pre-existing prototype table idempotently; Development startup applied `AddAttemptSectionType` successfully.

## Last Session Summary

Implemented the first Writing UI vertical slice: section-scoped Attempt creation/timing, stable seeded Writing question IDs, resume-safe accepted sequence reporting, and a responsive React Writing workspace with themes, font scaling, autosave status, and word counts.

The Catalog migration `20260825040421_InitialCatalog` is applied to the local Windows PostgreSQL `ielts_db` database, and the seeded exam endpoints were manually verified.

## Next Session Startup

1. Add review flags, idempotent submit, and immutable accepted-answer snapshot (`WEB-005`, `ATT-006`).
2. Add a Catalog/Attempt test project and persistence tests against PostgreSQL when Docker or a local PostgreSQL instance is available.
3. Complete Catalog JSONB schema and publish validation (`CAT-003`).
4. Add objective scoring and a basic JSON result (`SCORE-001`, `REPORT-001`).
