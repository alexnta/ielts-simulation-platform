# Entry UI/UX polish — 2026-09-12

## Audit and implementation plan

Source of truth: `DESIGN.md`; existing exam rules remain in `.agent/ui-ux-rules.md`.
Live desktop baseline inspection found a long contiguous paper list, detached account strip
above the brand, weak form hierarchy and a Sign out action shown while signed out.
The bounded pass improves library/staff entry screens, not the timed exam model.

1. Capture baseline, define portal palette/hierarchy and lock result-count/reset/code behavior
   with regression tests (initial run: two new failures, 11 existing cases passed).
2. Restructure library cards into a responsive two-column desktop/single-column mobile grid;
   retain paper metadata, callbacks and start eligibility. Add visible paper codes, counts,
   filter reset, and textual progress badges using existing history data.
3. Place candidate account UI below branding; classes/history follow the library. No auth
   requirements added. Preserve optional display-name and signed-in profile semantics.
4. Polish staff entry with solid navy/teal palette, labelled password visibility toggle,
   role-aware active navigation and no signed-out logout button. Keep exact credential values
   and the existing endpoint, token storage, error handling and return navigation.
5. Verify regression tests, build/lint/typechecks, browser layout/accessibility/focus and
   screenshots; deploy web only after checks with a fresh rollback image tag.

## Files and runtime boundaries

- `frontend/ielts-web/src/SkillLauncher.tsx`, `SkillLauncher.test.tsx`: library structure,
  filter feedback, codes and status labels. Review found standalone open section attempts
  could incorrectly mark a Full test in progress; added a failing regression first and moved
  the standalone status check after the Full-session branch. No grading/history mutation.
- `frontend/ielts-web/src/App.tsx`: account slot, class-panel placement and signed-in header
  anchors for classes/history; attempt,
  autosave, timer, submission and API hooks unchanged.
- `frontend/ielts-web/src/index.css`: replace old library rules (including conflicting mobile
  overrides), scoped portal tokens, spacing and keyboard focus; preserve exam theme rules.
- `frontend/ielts-web/src/libraryEnhancements.css`: search icon, responsive fields and count/reset row.
- `frontend/ielts-web/src/admin/{AdminApp,LoginPage}.tsx`, `adminEntry.css`, `LoginPage.test.tsx`:
  staff entry, responsive shell, focus, visibility control and auth regressions.
- `frontend/ielts-web/src/admin/MarkingPage.tsx`, `MarkingPage.test.tsx`: fix existing
  mount-time debounce that could reset page two. Deterministic fake-timer regression failed
  before fix, then all six targeted cases passed three times. Real changed search still
  debounces and resets pagination; unchanged normalized search is a no-op.
- `tests/e2e/specs/entry-polish.spec.ts`: desktop/mobile grid, filters, optional account,
  keyboard focus, axe, exact password body and invalid-login feedback (mock API only).
- `tests/e2e/specs/reading-notes.spec.ts`: add four-theme/extra-large text overflow sanity check.

SPA entry remains `frontend/ielts-web/src/main.tsx`; existing `package.json`, `vite.config.ts`,
Dockerfile and nginx config control build/serving. Backend remains Java 25 `backend/api` using
`application.yml`, not the removed .NET host. No API/request changes, dependencies, migrations,
content reimports or configuration edits. Previously deployed uncommitted Reading changes
and the unrelated `library-current.png` are preserved.

## Validation record

- Final `cd frontend/ielts-web && npm run lint && npm test -- --maxWorkers=1 && npm run build`:
  **179/179 tests passed in 23 files**, lint clean, TypeScript/Vite build passed.
- Independent static re-review: 14 files, no remaining blockers after the status/toggle fixes.
- Earlier full run exposed the pre-existing MarkingPage race (176/177); this was fixed at its
  source with a deterministic regression, not hidden by retries or weakened assertions.
- Baseline and interim screenshots inspected. Mobile staff form was initially below supporting
  copy; reordered it first and added a browser assertion that Sign in fits in an 844px viewport.
- Source assets: candidate `index-DmFMZ7Js.js`, CSS `index-8Hxb-jIl.css`; lazy staff
  `AdminApp-D8U4js_Z.js`, CSS `AdminApp-Og5cdmQr.css`.
- `cd tests/e2e && npm run typecheck`: passed.
- `E2E_BASE_URL=http://127.0.0.1:4177 npx playwright test specs/entry-polish.spec.ts specs/reading-notes.spec.ts specs/ui-improvements.spec.ts --reporter=list --output=/tmp/ielts-entry-polish-release`:
  **8/8 Chromium tests passed** against the final built preview. API routes mocked; no
  production attempts/authentication writes. Axe reports zero violations for checked library,
  staff entry, Reading and submission surfaces. Four exam themes with extra-large text retain
  enabled inputs and no horizontal page overflow (not a full manual audit of every theme).
- Desktop/mobile screenshots inspected; final mobile sign-in CTA fits above 844px even with
  an error message. Artifacts: `/tmp/ielts-entry-polish-release/`; baseline in `.omx/ui-polish/`.
- `git diff --check`: passed. Backend tests not rerun: no backend source/config changes.
- Docker build first process ended with exit 143 after Vite succeeded, before a runtime image
  was tagged; no live container changed. Re-running standard compose build rather than treating
  that interrupted run as a successful release. Final rollout result follows below.


## Production rollout

Standard compose build retry completed successfully: web image `de3e482693ff`.
`docker run --rm --network none --add-host api:127.0.0.1 ielts-web:latest nginx -t` passed.
Only the web service was recreated:

```bash
docker compose --env-file infra/compose/.env.prod -f infra/compose/compose.tailscale.yaml -p ielts up -d --no-deps --no-build --wait --wait-timeout 60 web
```

- Public `https://ieltstest.fun/` and loopback `http://127.0.0.1:8095/` HTML match the build
  byte for byte, as do all four candidate/staff JS/CSS assets listed above.
- Both real `/health/ready` endpoints return Healthy; both catalogues contain 18 exams.
- Exact comparison of API/PostgreSQL/Redis/backup container IDs and start times before/after
  confirms no restart or recreation of these services.
- The previous web image is retained as `ielts-web:rollback-entry-20260912`. If required,
  retag it `ielts-web:latest` and run the same no-build web-only up command; not executed.
- Logs/evidence: `.omx/ui-polish/` (ignored). No Git commit/push or persistent automatic CI/CD
  trigger was added. Changes were deployed from this verified working tree.

- Post-deploy `E2E_BASE_URL=https://ieltstest.fun npx playwright test specs/entry-polish.spec.ts specs/reading-notes.spec.ts specs/ui-improvements.spec.ts --reporter=list --output=/tmp/ielts-entry-polish-live`:
  **8/8 passed** on the public-domain release. Browser specs intercept API traffic; no real
  attempt/account writes. Real API health/catalogue and asset checks are recorded separately.
- Owned temporary preview server stopped after validation; production web remains running.

## GitHub handoff

The user subsequently requested publishing the deployed source to `origin/main`.
The delivery includes this entry polish and the earlier Reading inline-note repair,
with tests and documentation. `library-current.png`, local runtime artifacts and private
environment files are excluded. Authenticated fetch confirmed no divergence before
commit; the publication check compares local HEAD with the remote main ref.
This Git-only step neither changes production nor adds automatic deployment.
