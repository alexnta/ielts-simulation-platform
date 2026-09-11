# UI and performance improvement work — 2026-09-11

## Scope and acceptance plan

Improve the existing practice platform, not replace its framework or deploy changes to the live
tailnet. The authoritative applications are `backend/api` (Java 25 / Spring Boot, Maven parent
`backend/pom.xml`) and `frontend/ielts-web` (React / Vite). Local configuration remains
`backend/api/src/main/resources/application.yml`, the frontend `package.json` and `vite.config.ts`,
and `infra/compose/compose*.yaml`. No .NET host or `appsettings` / `Directory.Build.props` applies.

1. Lock save/recovery behavior with regressions before changing scheduling or serialization.
   Keep the Attempt batch wire format and durable recovery format compatible. Bound autosave
   waiting during continuous input, distinguish local durability from server acknowledgment,
   and prevent an older acknowledgment from claiming newer edits were saved.
2. Isolate countdown rendering without changing server deadlines, clock correction or expiry.
3. Improve submission counts, keyboard focus, result retry states and reduced motion.
4. Add accurate library labels, search/status filters, resume affordances and a Listening
   sound check before creating a timed attempt; improve audio failure/buffering feedback.
5. Add paged marking-queue reads without crossing module persistence boundaries or splitting
   a sitting's Writing tasks. Verify the backend contract before connecting the console.
6. Cache hashed JS/CSS explicitly while revalidating HTML and preserving all security headers.
7. Extend the isolated load harness to reflect full-answer snapshots, long essays, replay and
   submission bursts. Report measured results separately from untested capacity targets.

No new dependencies. No destructive commands against existing deployments. No content, scoring
equivalence, published versions or historical results are changed. Avoid schema migrations where
existing owned data and typed contracts suffice; document any necessary contract change explicitly.

## Verification

Run targeted Vitest and backend integration tests first, then frontend lint/test/build, Maven
verify, browser regressions against a test stack, nginx configuration/header checks and bounded
load checks only against an isolated disposable database. Record commands, results, limitations
and changed files below at completion. Timer, recovery and pagination changes receive a separate
review after implementation.

## Results

### Implemented changes

| Area | Files | Behavior |
| --- | --- | --- |
| Save/recovery | `src/App.tsx`, `useAutosave.ts` | Full-state batches retained; 700 ms idle debounce, 5 s maximum scheduling wait during continuous edits; shorten delay before the corrected deadline. Local IndexedDB commit and latest server acknowledgment are separate states. Failed sync offers Save to retry. |
| Countdown | `ExamCountdown.tsx`, `useAttemptDeadline.ts` | Only the countdown renders each second; the workspace locks at the server-corrected deadline. Visibility/clock resynchronization remains. Late expiry responses cannot reopen an exited attempt. |
| Submission/results | `SubmitDialog.tsx`, `SubmitDialog.css`, `ResultPage.tsx`, `index.css` | Unanswered/flagged counts, stable focus trap/restoration, busy guard, review action, static reduced-motion warnings, retryable transport errors and attempt-keyed result/review state. |
| Library/history | `SkillLauncher.tsx`, `AttemptHistory.tsx`, `libraryEnhancements.css`, `App.tsx` | Search and signed-in completion filters, accurate duration/Writing labels, complete L/R/W eligibility for Full, same-session completion tracking, history resume and full-session refresh/reconnect recovery. |
| Listening | `ListeningReadiness.tsx`, `ListeningWorkspace.tsx`, `listeningEnhancements.css` | Generated sound/volume check before fresh timed attempts, explicit confirmation, blocked-play and buffering feedback. A progressed non-replay/non-seek track never offers a reload that restarts it. |
| Marking | Scoring controller/service/views, admin `api.ts` and `MarkingPage.tsx` | Paged sittings retain both tasks, staff/teacher scope and complete filter semantics. Existing unpaged endpoint remains compatible. |
| Static delivery | `frontend/ielts-web/nginx.conf`, `tests/smoke/static-cache.sh` | Content-hashed JS/CSS cache for a year as immutable; HTML revalidates; missing assets return 404; security headers retained. API/media caching unchanged. |
| Load harness | `tests/load/autosave.js`, `payload.js`, `payload.test.mjs`, `.github/workflows/load.yml` | Cumulative snapshots/flags, long Writing, reconnect replay, synchronized submission bursts; checks assert accepted outcomes and latency, not merely HTTP 200. Requires disposable-target attestation. |

Frontend paths in the table are relative to `frontend/ielts-web` unless otherwise stated.
Tests accompany the changed components/hooks, App save integration, backend HTTP pagination and
teacher scope. Browser regressions are `tests/e2e/specs/ui-improvements.spec.ts`.

### API and persistence

- Additive `GET /api/admin/marking/writing/page`: optional `status`, `examId`, `q`;
  zero-based `page=0`, `size=25` (1–100); returns a page of `attempts`, `page`, `size`,
  `totalCount`, `examOptions: [{id, label}]`. Facets include all exams with Writing work visible
  to this marker, independent of status/search/exam/page filters. Negative pages/invalid sizes return 400. Staff authentication and teacher
  membership scoping are unchanged. A page contains sittings, never a slice through sibling tasks.
- Ordinary queue reads choose attempt IDs in SQL before loading essay entities. Free-text `q`
  still scans lightweight eligible metadata and resolves labels through typed directories;
  it does **not** have constant memory cost as the queue grows. Essay bodies are page-bounded.
- Redis duplicate/stale autosave responses now report `max(persistedSequence, bufferedSequence)`
  and `durableState=Buffered` when Redis is ahead of PostgreSQL. This fixes the lost-response/retry
  case without changing response shape or claiming that a database flush has completed. The
  change is in `AttemptService.java`, with a focused service regression test.
- The autosave route, request schema, full-state serialization, client IDs, sequence ordering,
  submit idempotency keys and local recovery schema are unchanged.
- No dependencies, migrations, published content, grading rules or historical result changes.

### Evidence and limits

Backend aggregate verification:

```bash
cd backend
MAVEN_OPTS=-Xmx256m ./mvnw '-DargLine=-Xmx384m -Dspring.test.context.cache.maxSize=2' verify
```

**Passed: 217 tests, 0 failures/errors/skips; all Maven modules built and API JAR packaged.**
Count uses fresh reports from this run, excluding two obsolete pre-existing reports in `target`.
The full run includes the final marking facet/teacher-scope tests and Redis duplicate regression.
Reduced heap/context-cache limits were command-only, to share this constrained host safely.
Log: `.omx/ui-performance/backend-verify.log` (local, ignored).

Frontend and browser verification:

```bash
cd frontend/ielts-web
npm run lint
npm test -- --maxWorkers=1 --minWorkers=1 --testTimeout=30000
npm run build
cd ../../tests/e2e
npm run typecheck
E2E_BASE_URL=http://127.0.0.1:19090 npx playwright test specs/ui-improvements.spec.ts
```

- **Passed:** lint, 154 tests in 21 files, TypeScript and Vite production build; E2E typecheck
  and all 5 Chromium tests against that production build served by disposable nginx.
- Browser checks include desktop/mobile search, mobile Writing review focus, submission keyboard
  focus across timer ticks, reduced-motion CSS, Listening readiness before attempt creation and
  retryable results. Axe found zero violations in the checked library and submission dialog.
  Desktop/mobile library screenshots were inspected; no horizontal page overflow at 390 px.
- An earlier concurrent run hit the unchanged ClassesPanel suite's 5 s test timeout (3 tests).
  Both the targeted rerun and final serial run passed. The 30 s override is command-only;
  committed assertions and timeout configuration were not weakened.
- Vite output: candidate JS 341.49 kB / 103.41 kB gzip; lazy admin JS 74.45 kB / 17.72 kB gzip.
  These are bundle sizes, **not** measured page-load or classroom-throughput improvements.

Infrastructure/payload checks from repository root:

```bash
node --test tests/load/payload.test.mjs
node --check tests/load/autosave.js
bash tests/smoke/static-cache.sh
git diff --check
```

**Passed:** 6 payload tests, JavaScript syntax check, disposable nginx configuration/header smoke
(`nginx:alpine`; also checked on `nginx:1.27-alpine` in the implementation slice), whitespace and
local Markdown-link checks. The temporary `ielts-ui-qa-web` server was removed after verification.
The existing live/development containers and their databases were not redeployed or modified.

- Browser UI tests use intercepted fixture APIs against a disposable nginx container serving the
  production frontend build. They make no live attempt/database writes. This validates browser
  interactions and delivery, not end-to-end backend submission/grading.
- IndexedDB commits and network delivery are asynchronous. The 5 s bound is a scheduling bound in
  an active browser; background suspension, storage failure and network latency can exceed it.
  The last-second flush is best effort; only server-accepted answers can enter the final snapshot.
- No production deployment was performed. The running tailnet remains on its existing build.
- No classroom-capacity, p95, Lighthouse or percentage speedup claim is made. The updated k6
  scenarios have not been run against a representative classroom workload in this session.
  `IELTS_LOAD_TARGET=disposable` is operator attestation, not automatic isolation detection.
- Full-answer autosave payload reduction remains deferred: safe replay and sequence compatibility
  take precedence over an unproved delta optimization.

### Documentation updated

`README.md`, `frontend/ielts-web/README.md`, `.agent/architecture.md`, `.agent/ui-ux-rules.md`, `.agent/active-context.md`,
`.agent/progress-checklist.md`, this record and `tests/README.md` distinguish local implementation,
verification and remaining deployment/load work. Existing deployment runbooks remain authoritative;
this change does not register a domain, modify DNS, issue certificates or redeploy the live stack.
