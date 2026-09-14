# Architecture and Design Patterns

## System Shape

### Reading note-completion presentation (2026-09-12)

`CAM-READING-TEST-01` and its Full Test copy already contain text, not screenshot-only
questions. Their persisted group instructions contain `(number) .........` markers while
each GapFill prompt repeats the sentence, causing duplicated question cards and collapsed
line breaks. The SPA now tokenizes fully mapped, single-blank Reading note/summary groups
at the presentation boundary. `questionGroupKinds.ts` owns strict recognition and number-to-ID
mapping; `NoteCompletionGroup.tsx` renders controlled inline inputs using the existing answer
and review callbacks. Ambiguous groups and structured word-bank summaries retain their
previous renderers. No API contract, scoring, persistence schema, question ID, published
version or attempt snapshot changes. This is a concrete persisted-content compatibility
requirement, not a general OCR parser. Local source verification is separate from deployment.

### UI / performance boundary decision (2026-09-11)

The improvement plan is `docs/ui-performance-improvements.md`. Autosave may gain a bounded
maximum wait and more precise local/server status, but server deadlines, accepted sequences,
idempotency and IndexedDB replay compatibility remain unchanged. Keep full-state batches unless
delta ordering and reconnect behavior can be proved by regression tests; smaller payloads do not
justify a recovery regression. Countdown rendering may be isolated, never made authoritative.
Redis duplicate/stale responses must report the maximum accepted persisted/buffered sequence
and label buffer-only acknowledgment as `Buffered`; an ACK must not falsely promise a completed
PostgreSQL flush. The existing response shape and per-client buffer lookup remain unchanged.
Late expiry responses must be ignored after leaving the associated attempt.
Submission dialogs must preserve focus across ticks and offer review counts. Reduced-motion
preferences replace flashing with a static, text-labelled warning, not removal of the warning.
Marking pagination must keep complete sittings and teacher scope, use owned Scoring queries and
typed directory contracts only, and preserve existing consumers with an additive contract.
`GET /api/admin/marking/writing/page` uses zero-based `page`, size 1–100 (default 25),
optional `status`, `examId`, `q`, and returns `attempts`, `page`, `size`, `totalCount`,
`examOptions: [{id, label}]`. Facets contain distinct exams with Writing work visible to the
caller, independent of current filters/page, so pagination cannot hide valid filter choices.
Free-text search scans eligible metadata plus typed directory labels before slicing; only
essay entity loading is page-bounded. No cross-schema join or identity denormalization is added.
No live deployment or persisted exam/result change is authorized by this local improvement pass.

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

## Class-scoped workspace decision (2026-09-13)

User approved replacing the separate Teacher/Editor experience with class-scoped collaboration.
The implementation contract is `docs/class-workspace.md`; DESIGN.md owns the shared portal UX.
This supersedes the earlier CLASS-006 deferral and single-staff-owner assumptions below, not
persisted AdminRole integer values, auth audiences, module ownership or exam immutability.
New Candidate accounts can own/teach/study different classes. Staff and Candidate IDs remain
explicitly namespaced; legacy ownership/member relationships are preserved. New candidate-owned
classes have null legacy teacher_id; typed Owner membership is authoritative. No automatic
identity-store merge or email-based permission grants. Classroom owns membership/invitations,
Catalog owns Public/Class visibility and authoring. Published content is immutable; public
approval is separate from private publication. Public copies are content-only, without keys.
Scoring/Report get new candidate-teacher access via a per-class intersection of students AND
assigned exam versions, never all papers of every shared student. Existing attempt owners keep
history access after leaving; new sittings/next full-test sections require current content access.
Archived classes deny new starts/authoring/invites while current teachers retain historical
results/marking via canReview. Draft revision hashes normalize JSON field order/whitespace before
comparison; published hashes keep the .NET compatibility algorithm unchanged.
No new dependencies, production rollout or timer/scoring changes authorized in this pass.

## Service Boundaries

### API Host

- Validate JWT issuer, audience, signature, expiry, and key rotation.
- Route public REST traffic to module endpoint mappings.
- Add trusted correlation and user-context headers after removing user-supplied copies.
- Apply route/user/IP rate limits.
- Do not contain exam, attempt, scoring, or report domain logic.

#### Caller Identity and Rate-Limit Policy (2026-08-30)

- Three windows, each per caller per minute: staff sign-in (10), candidate sign-in and registration (15), everything else (1200). Anything with a password behind it is counted apart from ordinary traffic; the public limit is sized for a class autosaving and would let a script try a password over a thousand times a minute.
- The caller's address is read from `X-Forwarded-For` counting `trusted-proxy-hops` entries from the right, not from the left. In the deployment as it stands the two readings agree — Caddy discards a caller-supplied chain and writes what it observed, verified against the real containers, so the API is handed `<client>, <caddy>` — but that is a property of Caddy's defaults rather than of this code. Reading from the left fails open if that ever stops holding; reading from the right fails closed, which gets noticed.
- CORS allows no origin unless one is named in `ielts.cors.allowed-origins`. The SPA is served by the host that proxies `/api`, and so is the dev server, so nothing legitimate is cross-origin; allowing every origin let any page a candidate visited call this API from their browser and read the answer.

### Exam Catalog

Owns exams, immutable exam versions, sections, parts, question groups, questions, answer keys, and media metadata. Draft versions may change; published versions are immutable. Attempt receives an exam snapshot identified by a content hash.

### Attempt and Session Engine

Owns the attempt state machine, server-authoritative timer, answer mutations, snapshots, submit commands, and recovery. It is the only service that decides whether an attempt can accept an answer or submit.

#### Whose Attempt It Is (2026-08-30)

Sitting a test without an account stays supported, so an attempt nobody signed in for belongs to nobody and its id is the only thing its candidate holds. Once someone signed in, the attempt is theirs: read, answer, submit, session, and report all check it, and answer not-found to everyone else — not forbidden, so a caller cannot tell a wrong id from another candidate's. Ending someone else's test is the one thing here that cannot be undone.

`AttemptAccessPolicy` in the contracts block is how Report asks; Attempt is the only module that knows the answer, so there is one rule rather than two that can drift.

### Assessment and Scoring

Consumes submitted-attempt events. It owns objective answer matching, alternate answers, normalization rules, versioned raw-to-band conversion, and writing evaluation state. Consumers must be idempotent.

### Report and Analytics

Builds read models from grading events, stores history and skill analysis, and generates JSON/PDF reports asynchronously. It does not query another service's database.

### Classroom

Owns classes, who is in them, and which exam versions are assigned to them. It owns no exam, no
attempt, no candidate and no staff account: it holds the relationships between things the other
modules own, and asks those modules for anything it needs to display.

Built 2026-08-30 as `CLASS-001` to `CLASS-005`. What follows is the decision it was built to;
what it does not yet do is at the end of this section.

#### Classes, and what they scope (2026-08-30)

The product is becoming a place where a teacher runs a class rather than a library anyone can
walk into. Almost everything that needs is already here — candidate accounts, staff accounts with
roles, immutable published content, a marking queue that already resolves whose paper it is across
three modules. What is missing is scope: which people, which papers, and who may look at whose
result. That is what this module adds, and it adds nothing else.

**Teacher is a third role, not a rename of Admin.** `AdminRole` is persisted as the integer the
.NET enum used (Admin = 1, Editor = 2), and the display string travels in the JWT role claim,
through `AdminPolicies`, and into `ReportController.mayNotSee`. Renaming would touch all of it and
still leave the job undone, because somebody has to create teacher accounts and publish the
material that is shared between classes. `TEACHER(3)` is added beside the two that exist. The
console may print "Teacher" wherever it likes; the value on the wire does not move.

**A class is assigned an exam; it does not own one.** The alternative — an exam belongs to a class —
forces a copy of every Cambridge paper into every class that wants it, and makes the same paper in
five classes into five things that can drift apart. Assignment is a row in this module pointing at
an exam version, so `catalog.exam_versions` is not touched at all. That matters beyond tidiness:
attempts reference versions, and a version that could be edited to suit one class would move ground
under a paper somebody has already sat.

**An attempt is not stamped with a class.** Ownership of an attempt is already decided, by the
candidate who sat it, and `AttemptAccessPolicy` is the one place that answers it. Adding a class id
to the attempt would create a second answer to the same question and make the same paper sat twice,
for two classes, into something the model cannot describe. A teacher sees a result because the
student is in their class and the paper is assigned to it — a fact this module can answer without
Attempt knowing classes exist.

**The authorization axis stops being binary, and that is the expensive part.** Today staff means
staff: `ReportController.mayNotSee` grants any Admin or Editor sight of any attempt in the system.
A classroom makes it relational — this teacher may see this student because they share a class —
and that predicate has to be answerable from Report and from Scoring's marking queue. It arrives as
`ClassroomMembership` in the contracts block, owned by this module for the same reason
`AttemptAccessPolicy` is owned by Attempt: one rule, in the module that knows the answer, rather
than two copies that drift. Until that contract exists, no teacher-facing screen should be built on
top of the staff-sees-everything shortcut, because removing it later is harder than not writing it.

**Sitting a test without an account survives.** It is the low-friction path into the product and it
works. The public library stays open and anonymous; class material requires signing in, because a
class is a list of people and an anonymous attempt belongs to nobody. Both live together.

**Visibility, deliberately deferred.** In this first shape, published still means every candidate
can see it, and a class only adds organisation — "my classes" beside the public library, not
instead of it. Content only a teacher's own class may see needs a visibility flag on the exam and a
read path that stops being one list for everyone, and that is worth doing when teachers actually
author content rather than in advance of it. Publication itself keeps its current job: the
validation gate and the point after which content is immutable.

Persistence: schema `classroom`, migrations in the `V7xx` range, following the one-schema-per-module
numbering the other five use.

**Out of scope, and not by accident.** Streaks, experience points, leaderboards and daily goals are
motivation mechanics for a five-minute lesson; this is a sixty-minute examination somebody sits
because they have a test booked. Borrowing them would be copying the shape of a different product.
The value here is narrower: a teacher assigns papers, sees who sat them, sees the bands, and marks
their own class's Writing.

Still open, and now decided by not being needed yet rather than by argument: whether a class may
have more than one teacher, and what a student leaving a class should do to results the teacher has
already seen. Removing a student is implemented as removing the membership, which stops the teacher
seeing them and leaves every attempt and report exactly where it was. A student being in several
classes works and is not designed against.

#### What shipped, and what it left (2026-08-30)

The module owns `classroom.classes`, `class_members` and `class_assignments`, and answers three
contracts' worth of questions for other modules. Reading a report and the four Writing marking
endpoints ask `ClassroomMembership` when the caller is a Teacher, and answer not-found when the
student is not theirs. The register composes four batch contracts — membership here, names from
Candidate, labels from Catalog, sittings from Attempt, marks from Report — and holds a copy of
none of them.

Two contracts were added rather than reused, and the reason is worth keeping. `AttemptCandidateDirectory`
answers *this attempt, whose is it*, because a marking queue starts from submissions;
`CandidateAttemptDirectory` answers *these students, these papers, what happened*, because a
register starts from people. Asking the register's question through the queue's contract would mean
listing every attempt in the database and discarding almost all of it.

Historical deferral (superseded by the 2026-09-13 workspace decision): `CLASS-006` was not built: content only a teacher's own class may see needs a visibility flag on the
exam and a candidate library that stops being one list for everyone. Until then a class organises
published material rather than scoping it, which is why the student's panel sits above the public
library rather than replacing it.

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
- The API image (`backend/Dockerfile`) builds with Maven and runs on a JRE, carrying the OpenTelemetry Java agent disabled by default; the container healthcheck uses a bash `/dev/tcp` probe rather than adding a HTTP client to the runtime layer.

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

### Clock Synchronization (2026-08-30)

- `GET /api/time` returns `{ serverNowUtc }` and nothing else. It is the only thing the countdown is measured against.
- The SPA stores an offset, not a timestamp: `offset = serverNow - (sentAt + roundTrip / 2)`, and renders `Date.now() + offset`. Halving the round trip keeps a slow connection from being read as a wrong clock. An unusable or unreachable reply keeps the offset already measured, because falling back to the browser clock is the failure being corrected for.
- Re-measured on load, every 60 seconds, on `visibilitychange`, on `online`, and before submit. A suspended laptop returns with a clock wrong by however long it slept, so measuring once at the start is not enough.
- Every attempt response carries `serverNowUtc`, so opening or resuming a test is itself a synchronization.
- `src/examClock.ts` holds this logic apart from the component that draws it, and is unit-tested: it is the part of the SPA that has to be right and the part a UI test cannot easily reach.

## Submit Ordering

Serialize answer flush, expiry, and submit per attempt using a row lock/version or distributed lock. The accepted command is the one whose server transaction commits before the deadline. Submit is idempotent and creates one immutable submission snapshot plus one outbox event.

### Running Out of Time Is an Ending, Not a Failure (2026-08-30)

Running out of time is how most candidates finish a section, so it cannot be the one ending that produces no result. Expiry used to set the status and stop there: no submission snapshot, no `AttemptSubmitted`, no score — a candidate who let the clock reach zero, or closed the laptop, lost the sitting entirely.

- `Attempt.sealExpired(now)` freezes an overdue attempt into the same immutable submission snapshot `submit` produces, stamped at `TargetEndAt` rather than at whenever it ran, and returns whether this call was the one that sealed it. Status stays `Expired`: the candidate did not submit, and the record should not say they did.
- `AttemptExpiryWorker` sweeps every two seconds for attempts past their deadline with `submission_json IS NULL`, in both `InProgress` and `Expired` — a late request flips the status without sealing, and an abandoned attempt is still `InProgress` because nobody has asked about it. `V203` adds a partial index for that query.
- Each attempt is drained from the Redis buffer, then sealed under its own row lock, so a sweep can never race a submit in flight. A second sweep, or a second API instance, finds a submission already there and does nothing.
- `applyBufferedState` refuses once `submission_json` exists: answers landing behind a frozen snapshot would no longer be what was graded.
- The SPA does not submit at zero. It stops taking answers, says so, and polls until the server has ended the attempt — the deadline is the server's, and the server acts on it whether or not a browser is still open. `Expired` reaches the same result screen as `Submitted`.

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

### Answer Equivalence V1 (decision, 2026-08-30)

Changing answer normalization is a review trigger in `constraints.md`, so this records the decision.

**The problem, measured.** A printed Cambridge key marks optional words with brackets — `(the) harbour`, `(a) doctor` — and alternatives with a slash. Neither convention survives being flattened into a JSON string, and the loaded content shows the result: of 446 written-answer questions currently published, **430 carry exactly one accepted answer**, and none of the 473 accepted strings contains a bracket or a slash. The one hand-listed example — `harbour, the harbour, harbor, the harbor` — is exactly the work this was leaving to editors. A candidate who wrote "the harbour" against a key of "harbour" lost a mark they had earned, and nothing in the platform would ever have shown that it happened.

**The decision.** `AnswerEquivalence` (scoring domain, `VERSION = 1`) generates the variants of a written answer, and two answers match when their variant sets intersect — on both sides, so a key need not have anticipated which way round the candidate would write it. Version 1:

1. Typographic punctuation folds to ASCII. A curly apostrophe is the same character as a straight one; which one arrives depends on the keyboard.
2. Surrounding punctuation is dropped, so a trailing full stop is not an error.
3. A leading `the`, `a` or `an` is optional — what the brackets in a printed key mean. Never to nothing: an answer that is itself an article stays itself, or every blank answer would be correct.
4. A hyphen may be a hyphen, a space, or nothing: `orang-utan`, `orang utan`, `orangutan`.
5. British and American spellings of one word are one answer, **from a fixed list rather than a rule**. A blanket `-ise`→`-ize` would accept "surprize", "exercize" and "promize", which are misspellings and should cost the mark.

**What deliberately still costs a mark**, because being lenient is its own failure — a band easier to reach than the real one is not a practice estimate of anything: spelling mistakes, singular against plural, a synonym, extra words, a different word order, and any dialect pair not on the list. Those still have to be listed in the key, and the admin key editor now says so.

Multiple-select is unaffected: those answers are option ids, not English, and there is nothing about "B" to be equivalent to.

**Scope of effect.** Grading is idempotent per event, so attempts already graded keep the result they were shown; the rules apply to everything graded from here. Re-grading historical attempts would move scores candidates have already seen and is a deliberate operation, not a side effect of deploying this.

**Provenance (decision, 2026-08-30).** `GradedAttemptResultV1` carries `answerEquivalenceVersion`, so a score records the rules that produced it and the column can be queried to decide what a re-grade would cover. Three things were settled to make that safe, and the reasoning matters more than the field:

- **The schema version stays 1.** `AttemptGradedConsumer` gates on `schemaVersion != GRADED_ATTEMPT_V1` — an equality check. Bumping to 2 would reject every `AttemptGraded` event still unprocessed in the scoring outbox at deploy time, retry it to the dead-letter table, and lose those candidates their reports. An optional added field is compatible in both directions; a version bump would buy nothing and cost that.
- **The field is nullable, and null is the honest value** for the results already stored: they were graded before the rules were versioned, and defaulting them to 1 would claim they were marked under rules that did not exist yet. It is also what makes them findable if they are ever re-graded.
- **Both directions were asserted rather than assumed** (`GradedResultCompatibilityTests`): a document written before the field still reads, with null rather than zero; and a document carrying a field the reader does not know about still reads, which is what makes a rollback or a half-finished deploy safe.

`report.attempt_reports` gains a nullable `answer_equivalence_version` column in `V402`, mirroring `band_conversion_version`, because "which papers were marked under the old rules" is a query, not a JSON field.

### Provisional Band Conversion

`BandConversionTable.V1` maps the fraction of correct objective answers to bands (2.5–9.0). It is flagged `IsProvisional` everywhere it is exposed, a minimum band floor applies to any correct answer, and Writing-only attempts get no band because Essay questions are `PendingManual`. No UI or API copy may claim official IELTS equivalence.

## Write-Behind Buffering (ATT-004/005)

- `AttemptRedisBuffer` stores latest state in `attempt:latest:{attemptId}` with fields namespaced per client (`{client}:seq`, `{client}:a:{questionId}`, `{client}:r:{questionId}`), a bounded mutation stream, and an `attempt:buffered` index set with 24h TTLs. When `ConnectionStrings:Redis` is absent the buffer is an inert "unavailable" instance and all writes take the transactional PostgreSQL path.
- `POST /api/attempts/{id}/answers/batch` prefers the buffer path: it validates against the immutable snapshot, enforces per-client sequence monotonicity against the Redis state, and acknowledges `durableState: "Buffered"`. Any Redis failure falls back to the PostgreSQL transaction in the same request.
- `AttemptBufferFlushWorker` drains buffered attempts using short distributed locks (`attempt:flushlock:{id}`); `ApplyBufferedState` applies each client's batch only when its sequence is newer than the persisted sequence, so an older flush can never overwrite newer accepted answers. Buffer keys are cleared only after a committed flush.
- `GET /api/attempts/{id}` overlays buffered-but-unflushed state over PostgreSQL for in-progress attempts so a refresh never loses the last acknowledged answers. Submit flushes the buffer before creating the immutable submission snapshot.


## Portal presentation scope (2026-09-12)

`DESIGN.md` records the entry-surface design source of truth. Library/account composition
and staff entry share a scoped `--portal-*` palette; exam theme variables and state remain
owned by the exam shell. No new API/persistence contracts are introduced. Full-test library
status uses session-scoped history only. Marking search skips no-op normalized queries to
avoid a mount-time debounce resetting the selected page. Tests lock both presentation fixes.
