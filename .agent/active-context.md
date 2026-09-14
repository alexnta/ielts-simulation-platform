# Active Context

## Current State

- Class portal UI aligned and deployed (2026-09-14): `/classes/**` now reuses the main practice
  library's `PortalHeader`, library shell/tokens, account strip and Georgia intro. Removed the
  gradient/cyan workspace skin; aligned cards, controls, tabs and reused authoring UI. Roles,
  invitation/session behavior, API contracts, database and timed exam chrome are unchanged.
  Final verification: 205 unit tests, lint/build, browser typecheck and 9 Chromium mocked-API
  tests pass (computed-style parity, 1440/390/320 layouts, role/invite/axe regressions). Visual
  inspection and independent read-only review accepted. See `docs/classes-portal-ui.md`.
  Subsequently pushed source commit `d4ac349` to origin/main and deployed only web image
  `611598869209` from its committed archive. Fresh205 tests/lint/build/typecheck and9 public-domain
  Chromium UI checks pass; separate real-browser smoke verifies new UI, Healthy,18 published
  papers, private-route401 and7 exact assets. API/PostgreSQL/Redis/backup IDs/start times unchanged;
  API remains `8367ecefb230`. Rollback web: `ielts-web:rollback-classes-ui-20260914`.
  Release outcome is in `docs/classes-portal-ui.md`; documentation-only follow-up does not
  change deployed code. No pending release work or newly configured automatic deployment.

- Class workspace deployed and pushed (2026-09-14): application commit `35fbe0b` is on
  `origin/main`; production `https://ieltstest.fun` runs API `8367ecefb230` and web `ab82756967c1`,
  built from that committed archive with matching revision labels. V103/V702 succeeded;
  public/loopback readiness Healthy, all 18 published papers and content hashes preserved.
  PostgreSQL/Redis/backup IDs and start times unchanged; backup and old image tags retained.
  Fresh full backend verify passes (243 tests); frontend 204 tests/lint/build and E2E typecheck
  pass; 5 public-domain Chromium UI tests pass with mocked APIs. Separate real public browser
  checks verify Admin login, authenticated workspace/moderation reads, anonymous 401s, new SPA
  routes and all 7 JS/CSS assets. Public HTML only adds existing Cloudflare analytics.
  No production test fixtures created. Full outcome and schema-aware recovery caveat:
  `docs/runbooks/deploy-class-workspace-20260914.md`. Documentation-only follow-up does not
  change deployed code; no pending deployment work or newly configured auto-deploy pipeline.


- Class workspace implemented locally (2026-09-13): `/classes` now provides class-scoped
  Owner/Teacher (= class Editor)/Student roles, explicit Candidate vs Staff sessions, creation,
  join/invitation preview/accept, assignments, private authoring, results and Writing marking/
  annotations. `/admin/publication-requests` is the separate Admin public-approval surface.
  Existing anonymous Public practice and legacy staff roles are retained. Backend owns access;
  no cross-class access through guessed paper IDs, new attempts or report/marking lookups.
  Additive migrations: Catalog V103, Classroom V702. Existing Staff owners/Student rows and
  archived assignments are retained; Candidate-owned classes leave legacy teacher_id null.
  Archived classes stop new activity but current teachers retain historical review access.
  Draft Save uses canonical-JSON revision tokens and row locks; stale edits preserve local input.
  Published versions/keys and .NET hashes are unchanged. Public copies are content-only and
  require new objective keys. Private media uploads and authoring autosave are not introduced.
  Verification: 243 fresh backend test results pass (full reactor suites plus corrected-fixture
  and migration reruns), backend package passes, 204 frontend tests pass, lint/build and E2E
  typecheck pass, 5 Chromium preview tests pass (mocked API; desktop/mobile/axe/invites/roles).
  Reviewer accepted the backend fix slice. Exact commands and prior test-fixture repairs are
  recorded in `docs/class-workspace.md`. This local-only milestone was subsequently released
  together with API/frontend and V103/V702 by the authorized 2026-09-14 rollout above.

- GitHub handoff (2026-09-12): user requested publishing the deployed Reading and entry
  UI changes to `origin/main` (`alexnta/ielts-simulation-platform`). Authenticated fetch
  confirmed no divergence before commit. Delivery includes source, regressions and design/
  verification notes; excludes `library-current.png`, runtime artifacts and secrets.
  Publication verification compares the resulting commit with the remote main ref.
  This Git-only handoff does not rebuild/restart production or configure auto-deployment.

- Latest UI/UX polish and web-only rollout (2026-09-12): entry surfaces now follow
  `DESIGN.md` (navy/teal, responsive paper grid, codes/count/reset, account below brand,
  classes/history shortcuts, staff password visibility and mobile-first sign-in).
  Fixed standalone attempts incorrectly setting Full status, and the prior MarkingPage
  mount-debounce/page-reset race; both have regression coverage. Final source verification:
  179 unit tests, lint/build, E2E typecheck and eight preview browser tests passed.
  New web image `de3e482693ff`; public and loopback HTML plus all four JS/CSS assets match
  the build, readiness Healthy and catalogue 18 exams. API/PostgreSQL/Redis/backup IDs
  and start times unchanged. Rollback web: `ielts-web:rollback-entry-20260912`.
  Eight post-deploy public-domain browser checks also passed with mocked API traffic;
  details: `docs/entry-ui-polish.md`. Git publication is covered by the handoff below;
  no persistent automatic delivery workflow was configured.

- Admin login diagnostic (2026-09-12): user reported invalid credentials after
  deployment. Read-only comparison confirms the configured seed password matches
  the active account's stored hash and running API configuration. Local login and
  authenticated marking-page GET returned 200. A fresh real Chromium session on
  `https://ieltstest.fun/admin/login` also returned 200 and reached `/admin`.
  No password reset or account/config changes made; login checks update normal
  last-login metadata. A non-browser public request returned 403, but the actual
  browser sign-in succeeded. Credentials/tokens are not recorded in these notes.

- Latest deployment (2026-09-12): user explicitly requested deploying the pending
  UI repair. Built current working-tree web plus API and recreated only `web`/`api`
  in the `ielts` compose project; PostgreSQL/Redis were not restarted. Deploying API
  together was required by the Sep-11 admin `/api/admin/marking/writing/page` contract.
  Public `https://ieltstest.fun` and loopback serve identical new note-completion
  assets (`index-D59udGLO.js`, `index-Bb__dntY.css`); both readiness endpoints are
  Healthy and catalogue has 18 exams. Flyway reports no migration necessary.
  Rollback images retained as `ielts-web:rollback-20260912` and
  `ielts-api:rollback-20260912`. Source remains uncommitted/unpushed; see
  `docs/reading-note-completion.md` for local-test and deployment evidence.
  CI has test/build jobs only, not automatic production delivery. The admin pagination
  debounce race noted during this earlier release is fixed by the entry-polish pass above.
- Latest infrastructure update (2026-09-12): installed `cloudflared 2026.9.1`
  from Cloudflare's signed APT repository; user subsequently registered the systemd
  service with the private token. Fresh `systemctl is-active cloudflared` returns
  `active`. User reports `ieltstest.fun` works and selected public Access Bypass.
  This supersedes earlier token-pending/private-only deployment notes. Public routing
  and Access configuration have not been independently audited here. Application
  containers were not restarted during the Reading fix. Never record the tunnel token.
- Memory layer: initialized and current.
- Application source: Catalog, Attempt (with Redis write-behind), Scoring, Report, Admin, Candidate and Classroom modules are implemented; SPA covers Listening, Reading, Writing, Speaking, post-submit results, classes, and the admin console.
- Workspace baseline: Git repository, `backend/` Maven multi-module backend, React SPA, full-stack Docker compose, and CI workflow. The ASP.NET Core host it was ported from has been removed.
- Current phase: Phase 6 (full skill coverage) complete. Of Phase 5 hardening, REL-007 is closed and REL-005/008 remain open; REL-003 has a k6 harness and is IN_PROGRESS rather than TODO. Classroom is `CLASS-001` through `CLASS-006` done locally, including the 2026-09-13 class workspace.
- Latest (2026-08-30, second pass): password reset by email, a second Listening test from the CC BY 4.0 dataset, Speaking as a practice section with two published sets, and a generated `infra/compose/.env.prod` awaiting three operator values. The Cambridge licensing question is settled as personal, non-commercial use.
- Latest (2026-08-30, first pass): five pieces of work in one go — the marking queue's context, the score on its own page, Google sign-in, the marking screen itself (descriptors, per-criterion comments, notes on the essay), and exam editing with media upload. See the 2026-08-30 sections of the checklist.
- Latest (2026-08-30, third pass): a hardening pass, then Classroom. Hardening: `/actuator/health`
  stopped reporting the API as down when no SMTP relay is configured, the OpenTelemetry agent is
  pinned instead of taken from `latest`, the admin console is code-split out of the candidate
  bundle (383 kB to 321 kB), nginx compresses, candidate email is stored upper-cased for matching
  but shown as typed, and PBKDF2 went to 600,000 iterations with a silent re-hash on sign-in.
  Three test suites that need a running stack landed under `tests/` — smoke (API), Playwright
  (browser) and k6 (load) — with the first two in CI on every pull request.
- Latest (2026-08-30, fourth pass): Classroom. A teacher opens a class, students join with a
  six-character code, papers are assigned to the class, and a register shows who sat what with the
  band. Teacher is a third staff role. Staff-sees-everything is now relational for that role and
  unchanged for Admin and Editor.
- Latest (2026-08-30, fifth pass): a hardening and operations pass. `/api/classes/join` moved behind
  the sign-in window - forty guesses had come back 400 with no 429 among them, and the search
  shortens in proportion to how many classes exist. Staff addresses show as typed, matching the
  candidate fix, which also corrects the marker of record written onto every essay from now on. A
  teacher's marking queue became a query about their students rather than a filter over every essay
  in the deployment. `CAM-FULL-TEST-01` gives the Full test tab real content for the first time. An
  axe scan at WCAG 2.1 AA runs in CI and found two real defects on its first run. REL-007 closed
  with an opt-in collector/Prometheus/Grafana profile, verified running. The restore was rehearsed
  and written up. An exam can be renamed, which immediately exposed a seeder that looked its exam up
  by code and threw a duplicate-key violation on every start once it was renamed.
- Latest (2026-08-31, sixth pass): **deployed.** The stack runs as project `ielts` from a new
  `infra/compose/compose.tailscale.yaml` - the prod stack minus Caddy, publishing only
  `127.0.0.1:8095`, with `tailscale serve` on the host terminating TLS. The tailnet was chosen
  over the public-domain stack for a licensing reason rather than a technical one: `permitAll()`
  plus an unannotated `CatalogController` plus a static `/media/` means a public URL hands the
  Cambridge passages and the audio to anyone who finds it, which is precisely what
  `content-attribution.md` says the recorded position does not cover. Only the `catalog` schema
  was carried over from the dev stack (19 exams, 23 versions, 613 questions); the rest was left
  behind deliberately, because a whole-database restore would have brought 40 test candidates,
  194 smoke-test attempts and an administrator seeded with the password `compose.yaml` puts in
  git, silently replacing the generated one. `flyway_schema_history` was diffed first - 17
  migrations, identical. Also: `X-Robots-Tag: noindex` on the SPA and on `/media/`,
  `infra/compose/backups/` added to `.gitignore` (it was untracked and unignored, holding plain
  SQL dumps of every exam), and the placeholder `admin@FILL-ME.example.org` seed account
  replaced.
- Latest (2026-09-04, seventh pass): **reachable.** The stack was brought up as project
  `ielts` and is live at `https://ielts.taile07cc0.ts.net/` — 19 exams, 23 versions, 613
  questions, 18 published, media serving, backup service writing. The bring-up looked
  successful and was not: `tailscale serve` had been silently shadowed by the host's own
  nginx, whose `listen 443 default_server` on the wildcard claims `:443` on `tailscale0` too,
  so the tailnet URL was answering with an unrelated site under a certificate for the host's
  public IP. Fixed by pinning that server to explicit addresses — and a reload does *not* apply
  that, because nginx keeps the old wildcard socket, fails every new bind with `Address already
  in use`, and carries on serving the old config; `systemctl restart` is required and only the
  error log tells you. Also fixed: `docker compose` commands in the restore runbook and the
  README omitted `--env-file`, which the `${VAR:?}` guards reject even for `ps`, and
  `.env.prod.example` was missing `IELTS_LOOPBACK_PORT`.
- Latest local work (2026-09-11): UI/UX and performance improvements applied in source, with no
  live deployment. Library search/status filters and accurate Full/Writing labels; resumable
  history/full sessions; pre-attempt Listening sound check and policy-safe playback errors;
  accessible submission review, reduced motion, retryable results; independently rendered countdown;
  bounded full-snapshot autosave with truthful local/server status and stale-response guards;
  Scoring-owned marking pagination; immutable hashed asset caching and realistic guarded load
  scenarios. See `docs/ui-performance-improvements.md` for contracts, changed files and evidence.
- GitHub handoff (2026-09-11): user requested publication of the verified UI/performance and
  documentation changes to `origin/main` (`alexnta/ielts-simulation-platform`). The existing
  repository-specific SSH identity was verified by a successful fetch; local and remote main
  matched before committing. Delivery excludes `library-current.png`, generated artifacts and
  local runtime logs. GitHub push runs CI; it is not a live deployment.
- Last updated: 2026-09-11.

## Confirmed Baseline

- Backend is Spring Boot 4.1 on Java 25, Maven multi-module; one API host, modules: Catalog, Attempt, Scoring, Report, Admin, Candidate, Classroom. No module declares a dependency on another.
- Modules communicate through typed in-process contracts only: `CatalogExamSnapshotProvider`, `CatalogAnswerKeyProvider`, `AttemptAccessPolicy`, `AttemptCandidateDirectory`, `CandidateAttemptDirectory`, `AttemptBandDirectory`, `CandidateDirectory`, `CatalogExamDirectory`, `ClassroomMembership`, `IntegrationEventConsumer`, and the shared outbox dispatcher. The directory contracts are read-time batch lookups that let a screen owned by one module print what another owns. `AttemptCandidateDirectory` and `CandidateAttemptDirectory` are deliberately both there and point opposite ways: a marking queue starts from submissions, a class register starts from people.
- One PostgreSQL database, `ielts_db`, with module-owned schemas (`catalog` V1xx, `attempt` V2xx, `scoring` V3xx, `report` V4xx, `admin` V5xx, `candidate` V6xx, `classroom` V7xx); Flyway applies each module's migrations on startup. A schema holds no foreign key into another module's.
- Redis 7 is the write-behind buffer for Attempt answer mutations: per-client namespaced hash (`attempt:latest:*`), bounded mutation stream, index set, and per-attempt flush locks. PostgreSQL remains the only source of truth.
- Integration events flow Attempt submit → outbox → Scoring (inbox dedup) → `AttemptGraded` → Report read model. Band conversion V1 is provisional and must never be presented as an official IELTS score.
- Frontend is React 19/TS/Vite/Tailwind; question renderers cover TFNG, YNNG, MCQ, matching (drag/click/keyboard), table-completion, summary word-bank, gap fill, and essay editing.
- The candidate SPA has four routes: `/` (library, classes and exam shell), `/results/:attemptId` (the score, its review and the PDF), `/reset-password`, and `/admin/*`, which is loaded lazily so no candidate downloads the console. A finished paper leaves the exam shell — the score is never drawn under a running countdown.
- Server owns timer, attempt state, accepted answer ordering, submission, grading, and ending an attempt whose time has run out. Expiry produces the same immutable submission snapshot a submit does, so a candidate who runs out of time — the ordinary way a section ends — is marked like anyone else. The SPA stops taking answers at zero and waits; it never submits on the deadline's behalf.
- The countdown is drawn against a measured server offset (`GET /api/time`), re-measured periodically and on focus/reconnect. The browser clock is never the authority for anything.
- An attempt a signed-in candidate sat is theirs alone: everything that reads or changes it answers not-found to anyone else. An attempt sat without an account stays open to whoever holds its id, which is what makes a walk-in sitting work. The SPA therefore sends the candidate token on every attempt and report call, not only on the two that create one — omitting it returns 404 for the candidate's own paper, which is exactly how the signed-in flow was broken until 2026-08-30.

- Candidates may sign in with Google when `GOOGLE_OAUTH_CLIENT_ID` is set. Unset is a supported configuration: the SPA is told so, draws no button and never loads Google's script, and the endpoint refuses every token because there is no audience to check one against. Enabling it widens the SPA's CSP for `accounts.google.com`.

- A draft's source file is kept on `exam_versions.source_json`, which is what makes editing possible at all; editing replaces the draft in place rather than adding a version. Media uploads go through `POST /api/admin/media` into the directory the web tier serves read-only, and that directory must be writable by uid 10001 in Docker.

- Staff accounts have three roles. Admin and Editor are trusted with the whole deployment, as they
  always were. Teacher is trusted with their own students: reading a report, the marking queue's
  listing, and the four endpoints that open, mark, annotate and un-annotate one essay all ask
  `ClassroomMembership` and answer not-found when the student is not theirs. A teacher with no
  students gets an empty queue rather than everyone's. A class is *assigned* an
  exam version, never given one, so `catalog.exam_versions` is untouched by teaching.
- Three suites under `tests/` check the product as served rather than a part of it: `smoke/`
  (standard library only, safe to point at a deployment), `e2e/` (Playwright, one worker because
  sign-in is rate limited per caller), and `load/` (k6, not on pull requests because it writes
  thousands of attempts). CI builds the compose stack and runs the first two.

- **`main` is the only branch, local and remote** (2026-08-30). Five stale ones were deleted after
  checking each against `origin/main`. Four were fully contained in it. The fifth,
  `feat/full-skill-coverage`, was not - it predated the Java port, main holds its five subjects
  under later hashes, and merging it would have deleted 35,728 lines including the whole Java
  backend, the classroom module and every suite under `tests/`, while restoring the ASP.NET host
  that was deliberately removed. Its tip was `5f87d8dd14fec86f0bbc6de7d4e4ee01f6c83a35`; the objects
  survive in this clone until git collects them, so `git branch <name> 5f87d8d` brings it back if
  anyone ever wants to look.

## Decisions Pending

- Writing evaluation policy (manual-only Essay remains `PendingManual`; no band for Writing-only attempts).
- Band conversion table approval by a domain owner (V1 thresholds are provisional).
- Standard browser versus locked-down/kiosk deployment.
- Initial concurrency and latency SLOs (needed before REL-003 load testing is meaningful).

## Known Risks and Blockers

- REL-005 (chaos scenarios), REL-007 (dashboards/alerts need a collector stack) and REL-008 (staging
  UAT) require external tooling or environments. REL-003 no longer does — `tests/load/autosave.js`
  and the `Load test` workflow are in the repository — but it still needs a machine worth quoting a
  number from, and the SLOs under Decisions Pending before that number means anything.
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

### Local verification (2026-09-11)

- Full Java 25 Maven `verify`: 217 fresh tests passed, zero failures/errors/skips, all modules built.
- Frontend lint and all 154 tests passed with one worker and a command-only 30 s test timeout.
  Three unchanged ClassesPanel tests had hit the original 5 s limit during concurrent heavy work;
  they passed on both the targeted and final reruns. No committed assertion/timeout was weakened.
- Frontend TypeScript/Vite build, E2E typecheck and 5 Chromium fixture-API regressions passed;
  axe found zero violations on the checked library/dialog. Desktop/mobile screenshots inspected.
  Disposable nginx headers and 6 load-payload tests passed. Verification-only web container removed.
- Detailed production-build/browser/header/payload evidence and limits live in
  `docs/ui-performance-improvements.md`; historical counts below are not current validation.

### UI/performance follow-through (2026-09-11)

- Keep the current tailnet deployment untouched until a separate deployment request. These source
  changes require rebuilding the API and frontend images together before the paged console is used.
- Retain full-state autosave and IndexedDB replay compatibility. The 5 s maximum wait is a browser
  scheduling target; a final-window immediate checkpoint is not guaranteed server acceptance.
  Failed sync explicitly offers manual Save/reconnect recovery; no background retry is implied.
- Run the extended k6 scenarios on a disposable, representative host before quoting classroom
  capacity or a p95 improvement. This session adds realistic payload/threshold checks, not a
  classroom-capacity result. Free-text marking search still scans lightweight eligible metadata.
- Browser regressions in the improvement record intercept APIs and do not prove real full-stack
  submit/grading or deployed expiry. Those remain separate verification tasks.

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
2. Done 2026-08-31, on the tailnet rather than on a domain - see the sixth-pass note above and
   `docs/runbooks/deploy-tailscale.md`. `IELTS_DOMAIN` and `IELTS_TLS_EMAIL` are still FILL-ME
   in `.env.prod` and correctly so: only `compose.prod.yaml` reads them. **Still unverified on
   the deployment: that a test left to run out of time comes back marked.** The dev stack proves
   it, this one has not been asked yet. `tailscale serve` is configured as of
   2026-09-04 and the site answers on the tailnet. What remains is that a class-sized audience
   needs the public-domain stack with an access gate in front of it, because the tailnet free
   tier is about three users.
3. Decide whether to re-grade the papers marked before answer equivalence existed. They are
   findable — `answer_equivalence_version IS NULL` — and some of them contain a right answer
   marked wrong. Re-grading moves a score somebody has already been shown, so it is a decision,
   not a cleanup.
4. Settled 2026-08-30, and the private deployment is real as of 2026-08-31 - a tailnet with no
   port published. `docs/content-attribution.md` was audited against the live catalogue on
   2026-08-31 and had been describing about half of it: it named `CAM-READING-TEST-01..03` when
   the catalogue holds `..08`, and said nothing at all about `CAM-WRITING-T2-01..04`. Both now
   have sections. Reading 4-8 came from the collected PDFs in `~/ielts-content/Đề thi IELTS
   Reading/`, whose edition and publisher are recorded nowhere, so their provenance is weaker
   than tests 1-3 and the page now says so rather than implying a book that can be named. The
   question becomes live again only if the deployment is opened beyond the tailnet - and the
   tailnet's ~3-user free limit means opening it is what happens as soon as a class needs in.
5. Done 2026-08-30. The autosave and IndexedDB replay path has 21 tests, and the replay decision
   itself was extracted into `src/attemptRecovery.ts` so it could be tested at all.
6. REL-007 dashboards remain open from Phase 5. REL-003 has a harness now — `tests/load/autosave.js`,
   asserting NFR-PERF-001's 500 ms as a k6 threshold, run from the Actions tab — but it has only
   been exercised at 3 VUs, so no number is claimed for a classroom's worth of load yet.
7. `CLASS-006` is the classroom's open end: content only a teacher's own class may see needs a
   visibility flag on the exam and a candidate library that stops being one list for everyone.
   Worth doing when teachers actually author content, not before. Two smaller questions were left
   undecided with it: whether a class may have more than one teacher, and what should happen to
   results a teacher has already seen when a student leaves.
8. The library lists exams ordered by code, so the seeded four-question demo sorts above every real
   paper on every tab. The fix is naming, not code, but the console has no way to rename a
   published exam — that would need an endpoint or a re-import under a new code.
