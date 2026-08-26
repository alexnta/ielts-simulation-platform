# Active Context

## Current State

- Memory layer: initialized.
- Application source: Catalog and first Attempt start/resume vertical slice initialized.
- Workspace baseline: Git repository, `backend/backend.slnx` solution, one .NET API host with bounded modules, React SPA, local dependency compose stack, and CI workflow exist.
- Current phase: Phase C complete; Phase D Admin/Catalog verification in progress.
- Current sprint: Admin catalog operations and test hardening.
- Last updated: 2026-08-26.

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
- Platform run configuration is aligned on API port `5080` (HTTP only): the Local launch profile loads ignored local database credentials and the Vite proxy targets the same port. Ports 55564/55565 were abandoned because Windows Hyper-V excluded port ranges (55410-55809) blocked binding with SocketException 10013. Tracked appsettings no longer contains a password.
- CI now restores, builds, and tests the backend; the API Docker image builds successfully from the repository-root context with a minimal `.dockerignore` context.
- `Ielts.Api.Tests` includes production API smoke tests plus PostgreSQL 17 Testcontainers coverage for Attempt mutation persistence and submit/outbox idempotency.
- Catalog content schema V1 and publication validation are implemented. Published version 3 has structured Reading blocks, stable options/blanks, Listening practice media policy, Writing tasks, canonical hashing, and server-only answer keys.
- Attempt mutation contract V1 is implemented and the Writing SPA uses it. Local migration `20260825210000_AddMutationAndSubmissionIntegrity` is applied; runtime accepted/duplicate/stale and submitted/duplicate/conflict paths passed.
- Candidate Catalog listing now returns only the latest published version per exam plus section duration/part/question metadata; historical published versions remain available by immutable version ID for existing attempts.
- The SPA launcher presents Listening, Reading, Writing, and Speaking skill tabs with Reading selected by default. Reading and Writing are active, Listening indicates its workspace is pending, and Speaking remains outside the current MVP.
- Reading V1 renders structured passage blocks and True/False/Not Given, multiple choice, gap fill, and matching-headings options in an independently scrolling split pane. Question palette, review flags, debounced autosave, refresh restore, and idempotent submit are connected to Attempt V1.
- The Reading desktop navigator is now a passage-grouped right sidebar with timer, save/recovery status, review guidance, submit, and direct question navigation. Mobile opens the same navigator in an explicit panel.
- Frontend mutation batches are durably queued in IndexedDB before API transmission. Resume/reconnect replays higher sequences in order; accepted/duplicate batches clear locally, while conflicts remain for visible recovery.
- Catalog draft import supports three deterministic Academic Reading sources from `/mnt/d/ielts-project-ref/ielts-ai-dataset` when Local `Catalog:DraftImportRoot` is configured. It creates separate Draft exam roots, excludes source answer fields from candidate JSON, retains answer keys server-side, and records CC BY 4.0 attribution in `docs/content-attribution.md`.
- Source table-completion records have incomplete answers. They remain unpublished Draft review records until editorial correction and matching/table renderer coverage are complete; no migration or public API change was required.
- Admin SPA is implemented at `/admin`: JWT login, protected routes, exam list, JSON/manual import, draft answer-key editing, publish validation, immutable published-version view, and candidate-safe navigation. Frontend `npm run lint` and `npm run build` pass.
- Admin/Catalog tests add a PostgreSQL HTTP workflow and Admin password-hash unit coverage. All 19 tests now pass including Testcontainers: Admin/Catalog workflow, Attempt mutation/submit, Editor role boundaries, immediate token revocation, and migration apply.
- Admin/Editor role split is implemented. JWTs carry `role` (`Admin`/`Editor`) and `tokenVersion`; policy `AdminPolicy` grants full access while `CatalogEditorPolicy` (Admin or Editor) guards import, admin catalog reads, and answer-key updates. Publishing and user management stay Admin-only.
- Token revocation is immediate: `AdminTokenRevocationValidator` runs in JwtBearer `OnTokenValidated` and rejects tokens whose account is deactivated or whose `TokenVersion` no longer matches, returning 401 instead of waiting for expiry. Password changes and activate/deactivate bump `TokenVersion`.
- Admin user management is exposed via `GET/POST /api/admin/users`, `PUT /api/admin/users/{id}/password`, `PUT /api/admin/users/{id}/status`, and self-service `PUT /api/admin/auth/password`. Guards reject self-deactivation and deactivating the last active Admin. Responses never include password hashes.
- Migration `20260826090000_AddAdminRolesAndTokenRevocation` adds `Role` (default 1 = Admin for existing rows), `IsActive` (default true), and `TokenVersion` (default 0) to `admin.admin_users`. It was hand-written because `dotnet ef` builds were blocked by DLL locks at the time; the fixture applied it successfully and the full test suite passed.
- The candidate launcher header now links to `/admin` so the login entry point is reachable from the public site.
- All admin SPA copy is English per NFR-UX-003 (`docs/requirements/06-non-functional-requirements.md`); dates render with the `en-US` locale. The API launch profile binds HTTP-only `http://localhost:5080`; verified live: login returns a token, `/api/admin/users` returns the seeded Admin with role/active fields, and migration `AddAdminRolesAndTokenRevocation` applied to the local database.
- Fixed-window rate limits are now configurable via `RateLimiting:PublicApiPermitLimit` and `RateLimiting:AdminLoginPermitLimit` (defaults 120/10 per minute); the integration fixture raises both to 1000 so login-heavy tests do not hit 429s.
- The SPA admin shell now has logout, a Users page (Admin role only), and an Account page for self-service password change that forces re-login because the old token is revoked.

## Last Session Summary

Implemented the Reading-first candidate flow, opt-in draft content import, and Admin catalog workflow. The Catalog list hides technical revision history, the launcher organizes one exam by skill, Reading exercises answer/review persistence and submit through the server-authoritative Attempt contract, three CC BY Academic Reading sources can be loaded as unpublished drafts, and Admin users can import, edit, validate, and publish immutable versions.

The Catalog migration `20260825040421_InitialCatalog` is applied to the local Windows PostgreSQL `ielts_db` database, and the seeded exam endpoints were manually verified.

## Next Session Startup

1. Stop the stale `Ielts.Api` process if it reappears (it caused the port 55564 bind failure and DLL build locks), restart the Local API so `AddAdminRolesAndTokenRevocation` applies to the local `ielts_db`, then manually verify: create an Editor, log in as Editor, confirm the Users page is hidden, publish is forbidden, and deactivation revokes the browser token immediately.
2. Implement objective Reading scoring and the basic submitted result view.
3. Review the three imported draft Reading exams, fill missing table-completion answers, complete matching/table renderers, then publish each as a new immutable version; do not mutate version 3.
4. Add the Listening practice audio asset/controller and activate its launcher tab.
