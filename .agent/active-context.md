# Active Context

## Current State

- Memory layer: initialized and current.
- Application source: Catalog, Attempt (with Redis write-behind), Scoring, Report, and Admin modules are implemented; SPA covers Listening, Reading, Writing, post-submit results, and the admin console.
- Workspace baseline: Git repository, `backend/` Maven multi-module backend, React SPA, full-stack Docker compose, and CI workflow. The ASP.NET Core host it was ported from has been removed.
- Current phase: Phase 6 (full skill coverage) complete; Phase 5 hardening still has REL-003/005/007/008 open.
- Latest (2026-08-30, second pass): password reset by email, a second Listening test from the CC BY 4.0 dataset, Speaking as a practice section with two published sets, and a generated `infra/compose/.env.prod` awaiting three operator values. The Cambridge licensing question is settled as personal, non-commercial use.
- Current sprint (2026-08-30): five pieces of work landed in one pass — the marking queue's context, the score on its own page, Google sign-in, the marking screen itself (descriptors, per-criterion comments, notes on the essay), and exam editing with media upload. See the 2026-08-30 sections of the checklist. Next are real Listening content beyond Cambridge 16 Test 1, load testing, and dashboards.
- Last updated: 2026-08-30.

## Confirmed Baseline

- Backend is Spring Boot 4.1 on Java 25, Maven multi-module; one API host, modules: Catalog, Attempt, Scoring, Report, Admin. No module declares a dependency on another.
- Modules communicate through typed in-process contracts only: `CatalogExamSnapshotProvider`, `CatalogAnswerKeyProvider`, `AttemptAccessPolicy`, `AttemptCandidateDirectory`, `CandidateDirectory`, `CatalogExamDirectory`, `IntegrationEventConsumer`, and the shared outbox dispatcher. The three directory contracts are read-time batch lookups that let a screen owned by one module print names owned by another.
- One PostgreSQL database, `ielts_db`, with module-owned schemas (`catalog`, `attempt`, `scoring`, `report`, `admin`); Flyway applies each module's migrations on startup.
- Redis 7 is the write-behind buffer for Attempt answer mutations: per-client namespaced hash (`attempt:latest:*`), bounded mutation stream, index set, and per-attempt flush locks. PostgreSQL remains the only source of truth.
- Integration events flow Attempt submit → outbox → Scoring (inbox dedup) → `AttemptGraded` → Report read model. Band conversion V1 is provisional and must never be presented as an official IELTS score.
- Frontend is React 19/TS/Vite/Tailwind; question renderers cover TFNG, YNNG, MCQ, matching (drag/click/keyboard), table-completion, summary word-bank, gap fill, and essay editing.
- The candidate SPA has three routes: `/` (library and exam shell), `/results/:attemptId` (the score, its review and the PDF), and `/admin/*`. A finished paper leaves the exam shell — the score is never drawn under a running countdown.
- Server owns timer, attempt state, accepted answer ordering, submission, grading, and ending an attempt whose time has run out. Expiry produces the same immutable submission snapshot a submit does, so a candidate who runs out of time — the ordinary way a section ends — is marked like anyone else. The SPA stops taking answers at zero and waits; it never submits on the deadline's behalf.
- The countdown is drawn against a measured server offset (`GET /api/time`), re-measured periodically and on focus/reconnect. The browser clock is never the authority for anything.
- An attempt a signed-in candidate sat is theirs alone: everything that reads or changes it answers not-found to anyone else. An attempt sat without an account stays open to whoever holds its id, which is what makes a walk-in sitting work. The SPA therefore sends the candidate token on every attempt and report call, not only on the two that create one — omitting it returns 404 for the candidate's own paper, which is exactly how the signed-in flow was broken until 2026-08-30.

- Candidates may sign in with Google when `GOOGLE_OAUTH_CLIENT_ID` is set. Unset is a supported configuration: the SPA is told so, draws no button and never loads Google's script, and the endpoint refuses every token because there is no audience to check one against. Enabling it widens the SPA's CSP for `accounts.google.com`.

- A draft's source file is kept on `exam_versions.source_json`, which is what makes editing possible at all; editing replaces the draft in place rather than adding a version. Media uploads go through `POST /api/admin/media` into the directory the web tier serves read-only, and that directory must be writable by uid 10001 in Docker.

## Decisions Pending

- Writing evaluation policy (manual-only Essay remains `PendingManual`; no band for Writing-only attempts).
- Band conversion table approval by a domain owner (V1 thresholds are provisional).
- Standard browser versus locked-down/kiosk deployment.
- Initial concurrency and latency SLOs (needed before REL-003 load testing is meaningful).

## Known Risks and Blockers

- REL-003 (load test), REL-005 (chaos scenarios), REL-007 (dashboards/alerts need a collector stack), REL-008 (staging UAT) require external tooling/environments.
- PLAT-009 JWKS rotation is deferred: single symmetric-key issuer covers the MVP Admin JWT; revisit when a second service issues tokens.
- PLAT-013/PLAT-015 (MassTransit/Protobuf) remain reserved for module extraction per AGENTS.md.
- The 90-second silence placeholder (`/media/listening-practice-1.mp3`) belongs to the **seeded demo exam** built by `CatalogSeedData`, and only to that. Checked 2026-08-30: the published `CAM16-LISTENING-TEST-01` points at the real recordings — `/media/cam16/t1p1..t1p4.mp3`, 12-16 MB each, all serving 200 — so the earlier blanket warning about Listening audio no longer applies to real content.
- The SPA test suite is 70 tests: the exam clock, the word count, the answer inputs, the question navigation bar, and 40 over the admin console (source-format validation, annotation anchoring, band descriptors, `adminFetch`).
- Older note, now partly superseded: the SPA test suite covers the exam clock, the word count and the answer inputs. It does not cover the autosave/replay path, the workspaces, or the admin console; those are still only checked by hand. The rebuilt marking queue is covered on the backend by integration tests but its React has no test of its own.
- The marking queue has no paging. It resolves candidate and exam names at read time through the directory contracts and filters on them in memory, which is right for a class and wrong for a term's worth of papers. Paging needs identity denormalised onto the writing submission first.
- Staff still cannot open a candidate's full attempt report: `/api/reports/attempts/{id}` decides visibility with `AttemptAccessPolicy.mayAccess`, which knows only candidates, so an admin token gets 404. A marker therefore sees the essay but not the Reading and Listening result beside it.
- Answer equivalence V1 covers optional leading articles, hyphen/space, typographic punctuation and a fixed British/American list. It does **not** cover synonyms, word order, or numbers written out; those still have to be listed in the key by hand, and a missing one still marks a right answer wrong. The admin key editor now says which is which.
- Results graded before 2026-08-30 carry a null `answerEquivalenceVersion`: they were marked before the rules were versioned. That is queryable, so a re-grade can be scoped, but no re-grade has been run — scores candidates have already seen are unchanged.
- Two behaviours that a Java port gets wrong by default and that are now pinned by tests: Spring Data turns `save` into a merge for an entity with an assigned id (silently overwriting another exam's rows on an id collision), and `@Transactional` does nothing when the method is called from another method of the same bean (releasing the `FOR UPDATE` row lock immediately). Both were found by comparison against the .NET host, not by reading the code.
- Four .NET behaviours the code still reproduces because stored hashes and ids depend on them: unsigned Guid ordering, `Utf8JsonWriter`'s escape set, mixed-endian `Guid.ToByteArray`, and decimal division keeping the minimal scale. All are pinned by test and explained in `docs/dotnet-compatibility.md`; the .NET host is gone, so those tests are the only thing holding the line.

## Last Session Summary

Audited the platform, then fixed what the audit found, in order of what it cost a candidate.

The largest was that running out of time produced nothing. Expiry set a status and stopped: no
submission snapshot, no event, no score. A candidate who let the clock reach zero — which is how
most people finish a section — or who closed the laptop, lost the sitting. Expiry now freezes the
same immutable snapshot a submit does, stamped at the deadline, and a two-second sweep publishes
it for marking under a row lock. The SPA stops taking answers at zero and waits for the server
rather than submitting on its behalf, because the deadline is the server's.

Second, the countdown ran on the browser's clock. The server's time was read once at load and
overwritten by `Date.now()` a second later, so a machine ten minutes fast showed ten minutes less
time than the candidate had. There is now a `GET /api/time` endpoint and a measured offset,
corrected for half the round trip and re-measured on a schedule and on every focus and reconnect.

Then three things about who may do what: candidate sign-in and registration were counted in the
same 1200-a-minute window as autosave, so a password could be guessed at over a thousand tries a
minute; an attempt could be read, answered or submitted by anyone holding its id, including one
that belonged to a signed-in candidate; and CORS allowed every origin, so any page a candidate
visited could call the API from their browser and read what came back. All three are closed, with
anonymous attempts deliberately left open because that is what makes a walk-in sitting work.

One finding was wrong and is worth recording as wrong. The audit claimed the production rate limit
could be bypassed by sending an `X-Forwarded-For` header, because Caddy appends to a
caller-supplied chain. Caddy 2.11 does not: with `trusted_proxies` unset it discards what the
caller sent and writes what it observed. That was settled by standing the real containers up and
watching what arrived, not by reading more carefully. The limiter still changed — it reads the
chain from the right now — but as defence in depth, not a fix.

The SPA also had no tests at all: 7,600 lines holding the timer, the autosave and every answer,
checked only by `tsc` and a linter. It now has 30, over the exam clock (extracted into
`src/examClock.ts` for the purpose), the word count a Writing minimum is judged against, and the
answer inputs including deselect-to-empty and the Choose-TWO lock. `npm test` runs in CI.

Then the risk that was left: answer normalization. Measured before designing anything — of 446
published written-answer questions, 430 carried exactly one accepted answer, and no key retained
the bracket or slash convention a Cambridge key is printed with. `AnswerEquivalence` V1 now covers
the variants a marker accepts and nothing more; the decision, including what was deliberately left
out and why a blanket `-ise`/`-ize` rule was rejected, is in the architecture notes.

Verification: 162 backend tests pass, up from 108. 30 frontend tests pass. `npm run lint` and
`npm run build` pass. The nginx and Caddy configurations were validated against their real images.
The stack was rebuilt and the regression suite run against it: 27 checks, up from 20, now including
that "the population" is marked correct against a key of "population" while "populaton" and
"businessman" are still wrong, and that a paper left to run out of time with nobody watching comes
back marked and recorded as Expired rather than pretending it was submitted.

## Next Session Startup

### How to run (quick reference)

- Full stack in Docker (WSL): `docker compose -f infra/compose/compose.yaml -p ielts-fullstack up -d --build` → SPA http://localhost:8090 (nginx proxies `/api`), API http://localhost:8080, own postgres/redis containers. Stop with the same command + `down` (add `-v` to wipe data volumes). RabbitMQ only runs with `--profile deps`.
- Local dev: `cd backend && ./mvnw install -DskipTests` once, then `./mvnw -pl api spring-boot:run` (http://localhost:5081). Needs a local PostgreSQL and a JDK 21+; configuration is environment variables, defaults in `api/src/main/resources/application.yml`. Redis is optional — without it the Attempt module writes answers straight to PostgreSQL. Then `cd frontend/ielts-web && VITE_API_PROXY_TARGET=http://localhost:5081 npm run dev` → http://localhost:5173.
- Rebuilding while the jar is running corrupts the running process's classpath: stop the app, or run a copy of the jar, before `./mvnw install`.

### Next actions

1. **Blocked, and not for the reason this note used to give.** Building Cambridge 16 Listening
   Tests 2-4 needs the question papers, and they are not in the source material. What is there,
   checked file by file on 2026-08-30:
   - audio for all four tests, sixteen parts, in `~/ielts-content/media/cam16` — present;
   - the audioscripts for all four, in `ocr-cam16/cam16-tail.txt` — present;
   - the Listening answer keys on pages 122/124/126/128 — **half usable**. The two-column key
     layout collapsed in OCR: word answers survive intact, letter answers do not. Verified by
     comparing page 122 against Test 1, which is built and therefore known: Part 1 came back
     `egg, tower, car, animals, bridge, movie/film, decorate, Wednesdays, Fradstone, parking`,
     exactly right, while Part 2 came back `>-WNAONOTADW?FSO` against a true key of
     `C A B C H C G B I A`. So roughly half of each test's key — the multiple-choice and
     matching halves — is unrecoverable from what is on disk;
   - the Listening **question papers**: Test 1 only, in `ocr-cam16/cam16-listening.txt`.
   Pages 8-32 and 98-143 were OCR'd; **pages 33-97 never were**, and that is exactly where Tests
   2, 3 and 4 live. Searched for the source on 2026-08-30 and it is not on this machine: every
   PDF, EPUB and DJVU on the filesystem was listed and none is Cambridge 16, and the one archive
   that might have held it, `~/IeltsSimulationProject.7z`, is truncated and unreadable
   ("Unexpected end of archive") as well as being project source rather than the book. Do not
   search again; the material has to come from outside. Tests 2-4 cannot be
   built without inventing the questions, which would put material in front of candidates that is
   not the Cambridge paper it claims to be. Either re-OCR the question pages from the book, or
   build from `ocr-cam20`, which does carry two Listening question papers — though no Listening
   answer keys, so those would have to come from somewhere too.
2. Redeploy the production stack. `compose.prod.yaml` was validated structurally on 2026-08-30
   (all six services and every variable resolve) and `infra/compose/.env.prod` now exists with
   generated secrets. Three values are still marked FILL-ME — the domain, the TLS email and the
   media root — because only the operator knows them, and the stack refuses to start until they
   are set. After deploying, check that a test left to run out of time comes back marked.
3. Decide whether to re-grade the papers marked before answer equivalence existed. They are
   findable — `answer_equivalence_version IS NULL` — and some of them contain a right answer
   marked wrong. Re-grading moves a score somebody has already been shown, so it is a decision,
   not a cleanup.
4. Settled 2026-08-30. The operator's position is personal, non-commercial use on a private
   deployment, with no redistribution; that is recorded in `docs/content-attribution.md`. It
   becomes a live question again only if the deployment is opened beyond that.
5. Done 2026-08-30. The autosave and IndexedDB replay path has 21 tests, and the replay decision
   itself was extracted into `src/attemptRecovery.ts` so it could be tested at all.
6. REL-003 load testing and REL-007 dashboards remain open from Phase 5.
