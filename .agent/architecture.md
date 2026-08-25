# Architecture and Design Patterns

## System Shape

The platform is a modular monolith with a standalone React SPA. The API host owns process lifecycle, authentication, rate limiting, health checks, and HTTP routing; domain modules own their application and persistence boundaries:

```text
React SPA -> Ielts.Api -> Catalog module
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

- Database schema evolution is code-first with EF Core migrations.
- Each module owns its `DbContext`, entity configurations, migrations, and PostgreSQL schema.
- The Catalog module owns the `catalog` schema and its initial migration; other modules must not add Catalog tables to their migrations.
- Development startup may apply pending migrations and seed deterministic practice content. Production deployments must apply migrations as an explicit deployment step before serving traffic.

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

## Recovery Precedence

```text
Server status/timer > PostgreSQL accepted sequence > Redis pending sequence > IndexedDB pending sequence
```

Local mutations with higher sequence may be replayed only while the server attempt is still accepting commands. Rejected late mutations must be surfaced as a conflict, not silently applied.
