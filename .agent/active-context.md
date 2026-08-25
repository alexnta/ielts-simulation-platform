# Active Context

## Current State

- Memory layer: initialized.
- Application source: Phase 1 baseline initialized.
- Workspace baseline: Git repository, `backend/backend.slnx` solution, one .NET API host with bounded modules, React SPA, local dependency compose stack, and CI workflow exist.
- Current phase: Phase 2 - MVP Requirements and Catalog.
- Current sprint: Sprint 1 - Requirements baseline.
- Last updated: 2026-08-25.

## Confirmed Baseline

- Backend is ASP.NET Core on .NET 10 LTS with C# 14.
- Backend is a modular monolith with one API host and Catalog, Attempt, Scoring, and Report modules.
- Modules use one PostgreSQL database for the MVP with explicit table ownership boundaries.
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

- No implementation exists yet, so contracts and schemas still need to be materialized in code.
- Official-system visual/content copying requires product and legal approval.
- Browser extensions cannot be fully prevented by SPA code alone.
- Band conversion tables and Writing grading policy require domain approval.

## Last Session Summary

Initialized the repository baseline, adopted a modular-monolith architecture, and documented the approved MVP software requirements in `docs/requirements/`.

## Next Session Startup

1. Read `AGENTS.md` and all relevant `.agent/` documents.
2. Implement Catalog `Exam` and immutable `ExamVersion` lifecycle inside the Catalog module.
3. Add PostgreSQL persistence and migration ownership to Catalog only.
4. Define the first versioned Catalog-to-Attempt snapshot contract.
5. Update this file and `.agent/progress-checklist.md` with evidence.
