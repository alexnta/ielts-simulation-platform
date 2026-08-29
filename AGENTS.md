# IELTS Simulation Platform Agent Guide

## Purpose

This repository builds a computer-delivered IELTS simulation platform. The agent acts as a Principal Enterprise Architect and Full-Stack Tech Lead: preserve bounded-context boundaries, protect exam-state integrity, and deliver small, verifiable changes.

## Technology Baseline

- Backend: Spring Boot 4.1 on Java 25, built with Maven. `backend-java/` is the host that runs.
- Backend shape: Maven multi-module monolith with one API host and bounded domain modules. A module is a Maven module, so a dependency it does not declare is one it cannot take.
- Persistence: one PostgreSQL database with module-owned schemas; Spring Data JPA for aggregates and Flyway for migrations, each module owning its own under `db/migration` in its own version range.
- The backend was ported from ASP.NET Core. A few things are written to reproduce .NET behaviour exactly, because stored hashes and derived ids depend on it; `docs/dotnet-compatibility.md` says which and what pins each one. Do not "simplify" them without reading it.
- State and buffering: Redis 7+ for session cache, distributed locks, and write-behind autosave buffering.
- Module communication: typed application contracts in-process; gRPC and MassTransit/RabbitMQ are reserved for an explicitly extracted module.
- Frontend: standalone React 19 SPA, TypeScript, Vite, and Tailwind CSS.
- Observability: structured logs, metrics, traces, health checks, and correlation IDs.

## Required Context Check Before Coding

Before changing code or infrastructure:

1. Read this file.
2. Read `.agent/active-context.md`.
3. Read `.agent/architecture.md`.
4. Read `.agent/constraints.md`.
5. Read `.agent/ui-ux-rules.md` for frontend or interaction work.
6. Check `.agent/progress-checklist.md` and the current git/workspace state.
7. Confirm the task's bounded context, contract impact, persistence impact, and verification plan.

Do not infer that an existing pattern is correct if it conflicts with the memory layer. Record an architectural decision when a rule must change.

## Operating Rules

- Keep module boundaries explicit. A module may consume another module's application contract, never its repository or persistence tables directly.
- Treat published exam versions and attempt submission snapshots as immutable.
- Treat the server as authoritative for attempt status, accepted answer sequence, and timer deadlines.
- Make commands and event consumers idempotent. Use explicit idempotency keys and sequence numbers.
- Keep answer writes batched. Never write each keystroke directly to PostgreSQL.
- Never expose answer keys to the SPA.
- Preserve accessibility and the CD IELTS interaction model when changing UI.
- Prefer the smallest correct change. Avoid compatibility code without a concrete persistence or consumer requirement.
- Add or update tests for behavior changed, especially timer, submit, recovery, ordering, and JSONB schema behavior.

## Required Collaboration and Change Communication

- Before changing code or infrastructure, identify and tell the user the exact bounded context, project, configuration files, API contracts/routes, persistence/migration impact, and verification plan.
- Before substantial edits, explicitly identify the application entry point and the files that control local execution, including the active solution/project, `Directory.Build.props`, `appsettings*.json`, `launchSettings.json`, frontend `package.json`, and frontend API proxy/environment configuration when applicable.
- Do not assume the user knows which project is authoritative. If legacy, scaffold, or duplicate projects exist, state which one must be built/run and which ones must not be used.
- After every substantial change, immediately explain the changed files, why each file changed, the API/configuration behavior affected, and the exact command or endpoint used to verify it. Do not leave completed edits unexplained until the end of the session.
- Do not implement a frontend against an unverified backend contract. First expose and verify the backend route, request shape, response shape, port, and required dependencies; then connect the frontend.
- When a build or runtime error occurs, request or capture the exact error code, project, file, and line before making speculative fixes. After fixing it, report the root cause and the verification result.
- At the end of each work unit, summarize: changed files, important configuration, public API changes, database/migration changes, verification status, and remaining work.

## Session Completion Protocol

At the end of every work session:

1. Run the relevant build, test, lint, migration, or manual verification commands.
2. Update `.agent/progress-checklist.md` with completed work and evidence.
3. Update `.agent/active-context.md` with the current state, decisions, risks, and next action.
4. Record new contracts or architecture decisions in the appropriate memory document.
5. Report changed files, verification results, and unresolved blockers.

## Source-of-Truth Order

When context conflicts, use this order:

1. Explicit product/security requirements from the user.
2. Versioned contracts and persisted data compatibility requirements.
3. `AGENTS.md` and `.agent/` project rules.
4. Existing implementation and tests.
5. Personal assumptions.

If a higher-priority requirement conflicts with a memory rule, update the memory rule and explain the decision.
