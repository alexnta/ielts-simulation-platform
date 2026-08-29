# Architecture and Design Patterns

## System Shape

The platform is a modular monolith with a standalone React SPA. The API host owns process lifecycle, authentication, rate limiting, health checks, and HTTP routing; domain modules own their application and persistence boundaries:

```text
React SPA -> api (Spring Boot host) -> Catalog module
                    -> Attempt module
                    -> Scoring module
                    -> Report module

Modules communicate through typed in-process application contracts.
Attempt <-> Redis buffer/cache/lock
All modules -> one PostgreSQL database with module-owned tables
```

## Service Boundaries

### API Host

- Validate JWT issuer, audience, signature, expiry, and key rotation.
- Route public REST traffic to module endpoint mappings.
- Add trusted correlation and user-context headers after removing user-supplied copies.
- Apply route/user/IP rate limits.
- Do not contain exam, attempt, scoring, or report domain logic.

### Exam Catalog

Owns exams, immutable exam versions, sections, parts, question groups, questions, answer keys, and media metadata. Draft versions may change; published versions are immutable. Attempt receives an exam snapshot identified by a content hash.

### Attempt and Session Engine

Owns the attempt state machine, server-authoritative timer, answer mutations, snapshots, submit commands, and recovery. It is the only service that decides whether an attempt can accept an answer or submit.

### Assessment and Scoring

Consumes submitted-attempt events. It owns objective answer matching, alternate answers, normalization rules, versioned raw-to-band conversion, and writing evaluation state. Consumers must be idempotent.

### Report and Analytics

Builds read models from grading events, stores history and skill analysis, and generates JSON/PDF reports asynchronously. It does not query another service's database.

## Data and Contract Rules

- Module-owned persistence is mandatory; shared database does not permit shared repositories or cross-module table access.
- REST/JSON is the SPA boundary. gRPC and MassTransit are introduced only when a module is extracted or an asynchronous boundary is justified.
- Integration events use an envelope containing `eventId`, `eventType`, `schemaVersion`, `occurredAt`, `correlationId`, `causationId`, `aggregateId`, and payload.
- Use an outbox transaction when publishing events after a state change.
- Use inbox/idempotency records for consumers and command deduplication.
- JSONB is for versioned question definitions and snapshots; frequently filtered relational fields remain typed columns.

## Persistence Decision

- Database schema evolution is versioned SQL applied by Flyway on startup. Each module owns its migrations under `modules/<name>/src/main/resources/db/migration`, numbered in its own range (001 schemas, 1xx catalog, 2xx attempt, 3xx scoring, 4xx report, 5xx admin) so two modules cannot claim one version.
- Each module owns its `DbContext`, entity configurations, migrations, and PostgreSQL schema.
- The Catalog module owns the `catalog` schema and its initial migration; other modules must not add Catalog tables to their migrations.
- Development startup may apply pending migrations and seed deterministic practice content. Production deployments must apply migrations as an explicit deployment step before serving traffic.

### Catalog Content Schema V1

- Candidate group and question JSON uses `schemaVersion: 1`; group content declares `kind` as `passage`, `audio`, or `writing`.
- Reading passages are ordered structured blocks. Choice-based definitions expose stable option IDs; completion definitions expose stable blank IDs. Answer keys remain in server-only `AnswerKeyJson` and never enter candidate snapshots.
- Publication validates section/part/group completeness, ordering uniqueness, section-specific group content, question-type requirements, and answer-key shape before changing a draft to Published.
- The immutable content hash is SHA-256 over stable aggregate identities, ordering, candidate content, and server-only answer keys. JSON object properties are canonicalized before hashing.
- Published seed version 3 demonstrates the schema without changing version 2. JSONB columns are reused, so this schema version introduces no relational migration.
- `GET /api/catalog/exams` is a candidate launcher projection: it returns only the highest published version per exam with section duration, part count, and question count. Immutable older versions remain addressable by ID and are not deleted or changed.

### Draft External Content Import

- A fresh database seeds one practice exam so there is something to sit; set `ielts.catalog.seed-enabled=false` in production, where content belongs to editors.
- Table-completion rows are split into one question per answer-bearing blank; cells without answers become static skeleton text shared through the question definition `table` metadata, keyed by question number.
- Matching-headings options come from the group `word_bank` (roman-numeral prefixes stripped into stable option IDs). Summary-completion groups distribute a shared template and word bank across per-blank GapFill questions with `blankIndex` ordering.
- Draft imports are not published or exposed by candidate Catalog routes. Production does not run the seed/import initializer; production content loading remains an explicit deployment operation.

### Full-Stack Docker Compose

- `infra/compose/compose.yaml` is the single-command stack: `postgres` 17, `redis` 7 (AOF), `api` (Development environment so migrations/seed run on startup), and `web` (nginx serving the SPA, proxying `/api` and `/health` to the API, CSP and security headers, SPA fallback). RabbitMQ moved behind the `deps` profile.
- The API image (`backend-java/Dockerfile`) builds with Maven and runs on a JRE, carrying the OpenTelemetry Java agent disabled by default; the container healthcheck uses a bash `/dev/tcp` probe rather than adding a HTTP client to the runtime layer.

### Candidate Skill Launcher

- One Academic exam is presented through Listening, Reading, Writing, and Speaking tabs instead of exposing technical Catalog revisions as separate cards.
- Reading is the default skill during the Reading-first phase. Reading and Writing can create section-scoped attempts; Listening stays visible but disabled until its audio workspace is complete; Speaking remains outside the current MVP.
- The launcher projection is metadata only. Attempt creation still binds the selected published exam version and section to an immutable candidate-safe snapshot.

### Reading Candidate Workspace V1

- Desktop uses a fixed-viewport passage and question panes with independent vertical scrolling, a draggable keyboard-accessible divider (ratio persisted in localStorage), and an Inspera-style bottom question bar grouped by passage. Mobile collapses to Passage/Questions tabs plus the same bottom bar; panes retain usable width.
- Structured passage blocks render as React text elements; raw HTML is not injected. Current question renderers cover True/False/Not Given, Yes/No/Not Given, multiple choice (with click-again/Space deselect to empty string), gap fill, matching (drag/select/unassign), table completion, and summary word-bank questions.
- The former dark right sidebar (timer, submit, recovery) was removed 2026-08-27: timer, connection/autosave state, Save/restore, Exit, and Submit moved to the flat white top bar; question navigation moved to the fixed bottom bar shared by Reading, Listening, and Writing.
- Palette states expose current, answered, and review-flagged semantics through accessible labels and non-color indicators. Answer and review changes share Attempt mutation sequence ordering. Empty-string answers are valid mutations and clear a previous choice.
- Submit first saves pending state, then uses one stable browser-stored idempotency key per attempt. A submitted attempt disables inputs and cannot issue another submit command from the UI.
- Browser pending mutation batches are persisted in IndexedDB before transmission. Resume and browser reconnect load server state first, then replay this browser instance's higher sequences in ascending order. Accepted/duplicate batches are removed; a rejected/conflicting batch remains visible for recovery and is never silently applied. Submitted and expired attempts never replay local batches.
- Passage highlights and notes are client-only annotations in a separate IndexedDB database (`ielts-annotations`): highlights anchored by `{partId, blockKey, quote, prefix, suffix}`, notes anchored by part identity. They are not sent to the API and do not participate in mutation sequencing.
- While Listening audio plays, the top bar shows a pulsing "Audio is playing" indicator fed by the audio controller's playback callback; the controller still enforces `allowPause`/`allowSeek`/`allowReplay`.

### Listening Practice Policy

- The current product decision is practice mode with pause, seek, replay, and volume controls allowed.
- Catalog audio group content carries candidate-safe media metadata and explicit `allowPause`, `allowSeek`, and `allowReplay` flags.
- Audio playback position and controls do not alter the server-authoritative Attempt deadline.

### Admin Roles and Immediate Token Revocation

- `Ielts.Admin` owns `admin.admin_users` with `Role` (`Admin`/`Editor`), `IsActive`, and a monotonic `TokenVersion`. Password hashes stay PBKDF2-SHA256 and never leave the module in any response.
- JWTs carry `sub`, `email`, `role`, and `tokenVersion`. The API host's JwtBearer `OnTokenValidated` calls the module's `AdminTokenRevocationValidator`, so a deactivated account or a bumped token version fails authentication (401) immediately rather than at expiry. Password changes and activate/deactivate always bump the token version.
- Authorization policies: `AdminPolicy` (role `Admin`) guards user management and publishing; `CatalogEditorPolicy` (role `Admin` or `Editor`) guards import, admin catalog reads, and answer-key updates. The API host only composes policies; validation logic stays in the module.
- Admin user management guards reject self-deactivation and deactivating the last active Admin. The seed account remains a bootstrap mechanism only; operational accounts are managed through `GET/POST /api/admin/users`, `PUT /api/admin/users/{id}/password`, `PUT /api/admin/users/{id}/status`, and self-service `PUT /api/admin/auth/password`.
- Rate limit permit values are configurable (`RateLimiting:PublicApiPermitLimit`, `RateLimiting:AdminLoginPermitLimit`) so integration tests and deployments can tune them without code changes.

## High-Throughput Autosave

```text
Input -> client debounce (500ms-1s) -> IndexedDB queue -> Ielts.Api
       -> Attempt validation -> Redis latest-state hash + mutation sequence
      -> ACK -> hosted flush worker -> PostgreSQL upsert + outbox event
```

- Acknowledged data means accepted into the configured durable buffer, not necessarily flushed to PostgreSQL; the API must expose that distinction.
- Use a client instance ID and monotonically increasing client sequence.
- Latest answer state uses a Redis hash; ordered mutations use a bounded stream/list where replay/audit is needed.
- Flush workers use short per-attempt distributed locks, batch upserts, retry/backoff, and metrics for flush lag.
- PostgreSQL upsert must reject an older sequence from overwriting a newer answer.
- Redis is not the permanent source of truth. Configure persistence, TTL, monitoring, and recovery behavior explicitly.

### Section-Scoped Attempts

- `POST /api/attempts` accepts an optional section type for the selected candidate flow; the selected section type is persisted with the immutable snapshot.
- `Attempt.Start` resolves the persisted section against the snapshot and uses that section's duration for the server-authoritative deadline.
- The current Writing slice uses `sectionType: Writing`, a 3,600-second deadline, and stable Catalog question IDs for Task 1 and Task 2.
- Existing attempts migrated before section scoping default to `Listening`; this preserves their historical timer semantics while new section-specific attempts use their requested section.

## Server-Authoritative Timer

Store `StartedAt`, `TargetEndAt`, and all timestamps in UTC. Every command evaluates server time against `TargetEndAt`; client-provided remaining time and client clock are advisory only.

The client synchronizes server time at start/resume, periodically, on focus/reconnect, and before submit. It displays a locally interpolated countdown corrected by measured offset. On F5 or reconnect, server status and deadline take precedence over IndexedDB and stale UI state.

## Submit Ordering

Serialize answer flush, expiry, and submit per attempt using a row lock/version or distributed lock. The accepted command is the one whose server transaction commits before the deadline. Submit is idempotent and creates one immutable submission snapshot plus one outbox event.

### Attempt Mutation Contract V1

- `POST /api/attempts/{attemptId}/answers/batch` accepts `clientInstanceId`, a positive per-client `sequence`, typed answer mutations, and review-flag mutations keyed by stable question GUID.
- The server validates every mutation against the selected section of the immutable Attempt snapshot. String answers are used for current question types; multiple-select answers use a string array.
- Per-client accepted sequences are persisted in JSONB. Accepted and duplicate batches return 200; invalid batches return 400; stale or late batches return 409 and cannot overwrite accepted state.
- PostgreSQL `FOR UPDATE` serializes mutation and submit commands for an attempt. JSONB remains the current durable batch store; Redis buffering and the flush worker remain a later throughput layer.
- `POST /api/attempts/{attemptId}/submit` requires an idempotency key. The first timely submit creates a schema V1 immutable submission snapshot and one `AttemptSubmitted` outbox envelope in the same transaction. Repeating the same key returns Duplicate; a different key or late submit returns 409.

## Recovery Precedence

```text
Server status/timer > PostgreSQL accepted sequence > Redis pending sequence > IndexedDB pending sequence
```

Local mutations with higher sequence may be replayed only while the server attempt is still accepting commands. Rejected late mutations must be surfaced as a conflict, not silently applied.

## Outbox Dispatch and Scoring Pipeline

- `Ielts.BuildingBlocks.Outbox` provides a generic polling dispatcher: each module registers a keyed `IOutboxStore` plus `AddOutboxDispatcher(..., storeKey)`. Hosted services must be registered as explicit `ServiceDescriptor` entries because `AddHostedService<T>` deduplicates by implementation type and silently drops the second module's dispatcher.
- Dispatch uses the shared envelope (`eventId`, `eventType`, `schemaVersion`, `occurredAtUtc`, `correlationId`, `causationId`, `aggregateId`, payload JSON), exponential backoff, and dead-lettering after max attempts. In-process consumers implement `IIntegrationEventConsumer` keyed by `EventType`; a missing consumer dead-letters immediately rather than retrying forever.
- `Ielts.Scoring` owns `scoring.graded_attempts`, an inbox table keyed by `eventId` for idempotent consumption, and its own outbox for `AttemptGraded` V1. Redelivery of the same event is a no-op.
- `Ielts.Catalog` exposes `ICatalogAnswerKeyProvider` (server-only answer-key projection) for Scoring; answer keys never enter any candidate-facing response.
- `Ielts.Report` builds its read model from `AttemptGraded` events only. PDF generation is a queue table drained by a `FOR UPDATE SKIP LOCKED` worker; the PDF itself is written by a dependency-free writer (base-14 fonts, no HTML injection surface).

### Provisional Band Conversion

`BandConversionTable.V1` maps the fraction of correct objective answers to bands (2.5–9.0). It is flagged `IsProvisional` everywhere it is exposed, a minimum band floor applies to any correct answer, and Writing-only attempts get no band because Essay questions are `PendingManual`. No UI or API copy may claim official IELTS equivalence.

## Write-Behind Buffering (ATT-004/005)

- `AttemptRedisBuffer` stores latest state in `attempt:latest:{attemptId}` with fields namespaced per client (`{client}:seq`, `{client}:a:{questionId}`, `{client}:r:{questionId}`), a bounded mutation stream, and an `attempt:buffered` index set with 24h TTLs. When `ConnectionStrings:Redis` is absent the buffer is an inert "unavailable" instance and all writes take the transactional PostgreSQL path.
- `POST /api/attempts/{id}/answers/batch` prefers the buffer path: it validates against the immutable snapshot, enforces per-client sequence monotonicity against the Redis state, and acknowledges `durableState: "Buffered"`. Any Redis failure falls back to the PostgreSQL transaction in the same request.
- `AttemptBufferFlushWorker` drains buffered attempts using short distributed locks (`attempt:flushlock:{id}`); `ApplyBufferedState` applies each client's batch only when its sequence is newer than the persisted sequence, so an older flush can never overwrite newer accepted answers. Buffer keys are cleared only after a committed flush.
- `GET /api/attempts/{id}` overlays buffered-but-unflushed state over PostgreSQL for in-progress attempts so a refresh never loses the last acknowledged answers. Submit flushes the buffer before creating the immutable submission snapshot.
