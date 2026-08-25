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

- Attempt create/start/resume, typed answer/review mutations, per-client sequence idempotency, row-lock submit, immutable submission, and transactional outbox are materialized. Redis buffering/flush, outbox dispatch, Scoring, and Report remain pending.
- Official-system visual/content copying requires product and legal approval.
- Browser extensions cannot be fully prevented by SPA code alone.
- Band conversion tables and Writing grading policy require domain approval.
- Backend build verification passed with Windows .NET SDK 10.0.400 via `dotnet.exe`; the original compile failures were an `Attempt` namespace/entity name collision and an analyzer error in `FirstOrDefault()` over the snapshot list.
- Frontend dependencies initially lacked native optional bindings for `oxlint` and `rolldown`; `npm install` restored them and lint/build now pass.
- Catalog version 2 seed now explicitly adds a new `ExamVersion` graph when the root exam already exists, preventing EF from treating GUID-keyed seed entities as updates and throwing `DbUpdateConcurrencyException`.
- Attempt migrations now include `DbContext` metadata and the initial migration can baseline the pre-existing prototype table idempotently; Development startup applied `AddAttemptSectionType` successfully.
- Platform run configuration is aligned on API port `55565`: the Local launch profile loads ignored local database credentials and the Vite proxy targets the same endpoint. Tracked appsettings no longer contains a password.
- CI now restores, builds, and tests the backend; the API Docker image builds successfully from the repository-root context with a minimal `.dockerignore` context.
- `Ielts.Api.Tests` provides the first automated test project with two production-environment API smoke tests; PostgreSQL Testcontainers coverage is still pending.
- Catalog content schema V1 and publication validation are implemented. Published version 3 has structured Reading blocks, stable options/blanks, Listening practice media policy, Writing tasks, canonical hashing, and server-only answer keys.
- Attempt mutation contract V1 is implemented and the Writing SPA uses it. Local migration `20260825210000_AddMutationAndSubmissionIntegrity` is applied; runtime accepted/duplicate/stale and submitted/duplicate/conflict paths passed.

## Last Session Summary

Stabilized execution/verification, completed Catalog schema V1, and implemented Attempt mutation/submit integrity. Version 3 reimplements useful `ieltstrek` content concepts; Attempt now protects answer ordering, review state, deadlines, and immutable submission on the server.

The Catalog migration `20260825040421_InitialCatalog` is applied to the local Windows PostgreSQL `ielts_db` database, and the seeded exam endpoints were manually verified.

## Next Session Startup

1. Build Reading renderers, question palette/review controls, part navigation, and accessible split-pane behavior against Catalog/Attempt V1.
2. Add PostgreSQL Testcontainers race/persistence coverage for mutation and submit serialization.
3. Implement IndexedDB replay, then Redis buffering and PostgreSQL flush worker (`ATT-004`, `ATT-005`, `ATT-007`).
4. Add the Listening practice audio asset/controller after the Reading candidate flow.
