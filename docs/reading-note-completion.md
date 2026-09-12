# Reading note completion: inline answers (2026-09-12)

## Scope and diagnosis

The reported London Underground notes are already text. The candidate API exposes all six
numbered gaps inside group `instructions`, followed by six GapFill definitions repeating the
sentences. ReadingWorkspace used a plain paragraph (collapsing the source's line breaks) and
then six independent answer cards. Importing more papers would not fix that presentation.

Verified read-only against the live API:
`GET /api/catalog/exams/{examId}/versions/{examVersionId}` for
`CAM-READING-TEST-01` and `CAM-FULL-TEST-01`. Each Reading notes group maps all six markers
to six distinct existing question IDs. No attempt was created or content imported.

## Bounded repair and validation plan

1. Reproduce the persisted data shape in original-text regression fixtures before editing.
   Initial result: six inline-behavior failures and seven fallback cases passing.
2. Recognize only note/summary instructions with complete one-to-one numbered gap coverage,
   homogeneous single-blank GapFill definitions, no per-question image, and unique IDs/numbers.
   Unsupported/ambiguous data keeps its existing cards; word-bank summaries are unchanged.
3. Place controlled inputs and individually labelled Review buttons in the original notes.
   Preserve paragraphs and bullet line breaks, use existing theme/font tokens, and focus the
   inline input when selected through the question palette. Keep answer serialization unchanged.
4. Run unit tests, lint, TypeScript/Vite build and isolated browser verification with all API
   calls intercepted. Verify desktop/mobile layout, accessibility, answer/review save and
   refresh recovery. These browser checks must not write to the production database.

## Files and runtime boundaries

- `frontend/ielts-web/src/questionGroupKinds.ts`: guarded text-to-question token mapping.
- `frontend/ielts-web/src/NoteCompletionGroup.tsx`: inline controlled inputs and Review.
- `frontend/ielts-web/src/ReadingWorkspace.tsx`: renderer selection and palette focus.
- `frontend/ielts-web/src/index.css`: scoped wrapping, spacing, inputs and theme-aware state.
- `frontend/ielts-web/src/ReadingWorkspace.test.tsx`: rendering, ID mapping, fallback,
  recovery values, disabled controls and navigation regression tests.
- `tests/e2e/specs/reading-notes.spec.ts`: browser regression with an in-memory mock API.

SPA entry point remains `frontend/ielts-web/src/main.tsx`; npm scripts and Vite configuration
are unchanged. The backend host is `backend/api` (Spring Boot), not the removed .NET host.
There are no new dependencies, API routes, database migrations or source-content edits.
No live Docker container rebuild/restart, Git push or public deployment is part of this fix.

## Verification

- `cd frontend/ielts-web && npm run lint`: passed, no warnings.
- `npm run test -- --maxWorkers=2`: final run **170/170 tests passed**, 22 files,
  including 16 Reading workspace cases.
- `npm run build`: TypeScript and Vite production build passed.
- `cd tests/e2e && npm run typecheck`: passed.
- `E2E_BASE_URL=http://127.0.0.1:4177 npx playwright test specs/reading-notes.spec.ts specs/ui-improvements.spec.ts --reporter=list`:
  **6/6 Chromium tests passed** against the newly built, isolated preview; API routes
  intercepted, no production attempts created. Note test includes zero WCAG 2/2.1 AA
  axe violations, save/reload/Review recovery, palette focus and mobile overflow check.
- Notes-only rerun with `--output=/tmp/ielts-notes-root-visual`: **1/1 passed**.
  Desktop/mobile screenshots were visually inspected: inline controls and line breaks
  visible, no repeated Answer cards. These use original synthetic fixture text, not a
  pixel-match comparison with the user's textual screenshot description.
- Read-only live catalogue parsing: both `CAM-READING-TEST-01` and `CAM-FULL-TEST-01`
  map six markers to their six original IDs across five notes blocks.
- Independent code review: no blockers. `git diff --check`: passed.

### Known separate validation issue

Earlier full-suite runs passed 169/170, intermittently failing
`src/admin/MarkingPage.test.tsx:103`. Isolated reproduction identified an existing
mount-time 300 ms search debounce in `MarkingPage.tsx` that can reset pagination
while page-two rows have loaded. Final suite success does not resolve that race.
No admin source/tests were modified or assertions weakened; track a separate repair.

Backend tests were not rerun because backend/contracts/persistence are unchanged.
The temporary preview was stopped after verification. Production containers and
public deployment remain unchanged; no Git commit or push was made.


## Follow-up production deployment (2026-09-12)

The user subsequently explicitly requested deploying the pending change. This section
supersedes the local-only deployment status above; it does not rewrite the original scope.

The live web/API images were still from the Sep-4 deployment. Current frontend also needs
the Sep-11 additive `GET /api/admin/marking/writing/page` contract, so both web and API were
rebuilt together. CI configuration currently tests/builds source but has no production
rollout job: neither editing source nor pushing Git automatically recreates these containers.
No persistent automatic deployment trigger was added during this rollout.

Commands (repository root, existing private env file; no credentials copied into docs):

```bash
docker image tag "$(docker inspect --format '{{.Image}}' ielts-web-1)" ielts-web:rollback-20260912
docker image tag "$(docker inspect --format '{{.Image}}' ielts-api-1)" ielts-api:rollback-20260912
docker compose --env-file infra/compose/.env.prod -f infra/compose/compose.tailscale.yaml -p ielts build web
docker compose --env-file infra/compose/.env.prod -f infra/compose/compose.tailscale.yaml -p ielts build api
docker compose --env-file infra/compose/.env.prod -f infra/compose/compose.tailscale.yaml -p ielts up -d --no-deps --no-build --wait --wait-timeout 180 api web
```

Evidence:
- Both Docker builds passed; API Dockerfile packages with tests skipped. Backend source
  unchanged since the documented 217-test verification; no fresh full backend test claim.
- New web image `9bb3e21d87aa`, API image `cdecc6379e9a`; both start successfully.
- nginx configuration check passed. Flyway validates 17 migrations and explicitly reports
  schema 701 up to date, no migration necessary.
- `https://ieltstest.fun/` and `http://127.0.0.1:8095/` serve byte-identical new HTML,
  `/assets/index-D59udGLO.js` and `/assets/index-Bb__dntY.css`; both assets contain the
  note-completion renderer/styles. Direct curl uses `--noproxy '*'` to avoid an intermittent
  sandbox outbound-proxy 502 unrelated to the deployment.
- Both `/health/ready` return Healthy; both `/api/catalog/exams` return 18 exams.
- PostgreSQL/Redis start times remain Sep-4; Cloudflare service remains active.
- Build logs and before/after image/start-time records: `.omx/deploy-20260912/` (local, ignored).
- Source was deployed from the current working tree; no Git commit or push was made.
- Post-deploy browser verification: `cd tests/e2e && E2E_BASE_URL=http://127.0.0.1:8095 npx playwright test specs/reading-notes.spec.ts specs/ui-improvements.spec.ts --reporter=list --output=/tmp/ielts-deploy-20260912-browser`:
  **6/6 passed** against assets served by the new production web container. API traffic
  in these specs is mocked; no exam attempts were created or submitted in production.
  Public API health/catalogue checks above are separate real read-only checks.

Rollback, only if needed (not executed):

```bash
docker image tag ielts-web:rollback-20260912 ielts-web:latest
docker image tag ielts-api:rollback-20260912 ielts-api:latest
docker compose --env-file infra/compose/.env.prod -f infra/compose/compose.tailscale.yaml -p ielts up -d --no-deps --no-build --wait --wait-timeout 180 api web
```
