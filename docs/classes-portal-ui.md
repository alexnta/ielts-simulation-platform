# Classes aligned with the main practice portal — 2026-09-14

## Outcome and scope
User asked for `/classes` to look like the main website. The reference is the current
practice library, not a new theme. `DESIGN.md` records the visual contract.
This is a frontend-only change: no API, authorization, database migration, proxy,
package, exam-timer or answer-state changes. The initial implementation was local; the user
subsequently authorized GitHub push and web-only production rollout, recorded below.

## Plan and implementation
1. Lock existing behavior with WorkspaceApp/SkillLauncher regressions before changes.
2. Extract the existing header, rather than duplicate branding/navigation in another design.
3. Replace the workspace-only skin with the library shell/tokens and responsive layout.
4. Check style parity, role flows, expanded sign-in, long content, authoring and accessibility.

Changed files:
- `frontend/ielts-web/src/PortalHeader.tsx`: shared existing brand and practice/classes/results
  navigation; active destination uses aria-current. Existing main-page anchor behavior retained.
- `src/SkillLauncher.tsx`: consumes the shared header without altering the practice library body.
- `src/workspace/WorkspaceApp.tsx`: same library shell, account area, intro and content alignment;
  explicit staff identity switch preserved. Adds a keyboard skip link to the workspace content.
- `src/workspace/workspace.css`: removes gradient hero, cyan-specific colors, oversized rounded
  controls and heavy shadows. Uses existing --portal-* tokens, restrained cards and navy tabs.
  Scoped styling also aligns reused authoring controls; narrow field grids fit 320px.
  Standalone admin and `.exam-shell` styles are not changed.
- `src/workspace/WorkspaceApp.test.tsx`: new header/nav/history/explicit-session regression.
- `tests/e2e/specs/classes-portal-style.spec.ts`: four mocked-API browser checks comparing
  computed styles with `/`, active navigation, expanded sign-in, long members/invites and
  authoring on 1440px desktop / 390px / 320px mobile. Signed-in main-page fixtures use real
  response shapes and the parity test asserts no page errors.

Application entry: `frontend/ielts-web/src/main.tsx`. Local scripts/configuration remain
`frontend/ielts-web/package.json` and `vite.config.ts` (`VITE_API_PROXY_TARGET`, default5080).
Authoritative backend remains Java `backend/api`; no .NET project/configuration is used.
Existing `/api/workspace/**` routes are unchanged. Browser tests mock API traffic and do not
write production data.

## Verification
- Baseline: `cd frontend/ielts-web && npm test -- --maxWorkers=1 src/workspace/WorkspaceApp.test.tsx src/SkillLauncher.test.tsx`
  passed 22 tests before edits. New header regression failed for missing IELTS Simulation brand,
  then both suites passed 23 tests after implementation.
- Final `npm test -- --maxWorkers=1`: **205 tests / 29 files pass**.
- Final `npm run lint` and `npm run build`: **pass**. Initial test-only TS2769 was caused by
  using Playwright's `exact` option with Testing Library's getByRole; removing that unsupported
  option restores TypeScript validation without changing matching behavior.
- `cd tests/e2e && npm run typecheck`: **pass**.
- Built SPA served locally using `npm run preview -- --host 127.0.0.1 --port 4180 --strictPort`.
- `E2E_BASE_URL=http://127.0.0.1:4180 npx playwright test specs/classes-portal-style.spec.ts specs/class-workspace.spec.ts specs/entry-polish.spec.ts --reporter=list`:
  **9 Chromium tests pass**. Includes shared computed-style parity, desktop/mobile screenshots,
  overflow, role visibility, explicit invitation acceptance, keyboard and existing axe checks.
- Visual inspection of captured desktop classes, 320px expanded sign-in, 390px members and
  authoring screenshots confirms the shared portal appearance and readable wrapping.
- Read-only independent review: no blockers or required repairs; no exam/admin CSS leakage found.
- `git diff --check`: passes. Backend not rerun because backend/contracts/persistence are unchanged.

Local logs and before screenshots: `/tmp/ielts-classes-ui-20260914/` (ephemeral).
After screenshots: ignored `tests/e2e/test-results/`, reproducible with the command above.
Existing untracked `library-current.png` is untouched. No dependencies, secrets or generated
assets added to source. Production rollout was performed only after the subsequent explicit request.
Known pre-existing Teacher Remove UI/backend mismatch is not modified by this visual pass.


## Authorized push and deployment (2026-09-14)
Completed around 16:16 UTC / 18:16 Europe/Berlin.

- Source commit `d4ac3498a1fdc0bf9ba0aba6d06b98bfb3308ed2` pushed to `origin/main`;
  authenticated fetch found no divergence and remote main was verified with `git ls-remote`.
- Built from `git archive` of that commit, not the working directory or private environment files.
- Frontend image `ielts-web:classes-ui-d4ac349`:
  `sha256:61159886920968ddf67f5ebd227463593eb342858afd0f715e3176a57cd4d5ac`.
  The running web container has the matching `org.opencontainers.image.revision` label.
- Retained former web image `ab82756967c1` as `ielts-web:rollback-classes-ui-20260914`.
  Rollback for this presentation-only release can retag that web image and recreate web only;
  no database restore or API rollback is needed.
- Production uses Compose project `ielts`, existing private `infra/compose/.env.prod`,
  loopback8095 and public `https://ieltstest.fun`. No configuration/DNS/tunnel changes.
- Rollout command:
  ```sh
  docker compose -f infra/compose/compose.tailscale.yaml \
    --env-file infra/compose/.env.prod -p ielts up -d --no-deps --no-build web
  ```
- API, PostgreSQL, Redis and backup container IDs, image IDs and start timestamps are exactly
  unchanged. No migration runs or backend build/restart. API remains image `8367ecefb230`.

### Fresh release verification
- Repeated frontend `npm test -- --maxWorkers=1`: **205 tests / 29 files pass**;
  `npm run lint`, `npm run build`, E2E `npm run typecheck` and Docker build all pass.
- `E2E_BASE_URL=https://ieltstest.fun npx playwright test specs/classes-portal-style.spec.ts specs/class-workspace.spec.ts specs/entry-polish.spec.ts --reporter=list`:
  **9 Chromium tests pass**, including desktop parity, mobile320/390, expanded sign-in,
  authoring, member/invitation UI, keyboard and axe. These tests mock their API traffic.
- Separate real public Chromium smoke, without API mocks: `/classes` serves the new heading,
  shared header, active classes navigation and sign-in entry; desktop/mobile fit with no page
  errors. Public `/health/ready` returns Healthy; catalogue preserves all 18 published paper
  IDs/version IDs/codes. Anonymous `/api/workspace/classes` still returns401.
- All 7 JS/CSS assets match the running image byte-for-byte through loopback and public browser.
  Loopback HTML matches exactly; public HTML matches after removing only the existing Cloudflare
  analytics injection. No edge configuration changes or production test fixtures created.
- Fresh public screenshot inspected. Logs/screenshots: `/tmp/ielts-classes-deploy-20260914/`
  (ephemeral); mocked browser screenshots remain under ignored `tests/e2e/test-results/`.
- `git diff --check` passes; unrelated `library-current.png` remains untracked and untouched.
  A documentation-only follow-up records this outcome; deployed source revision remains d4ac349.
  CI success or automatic deployment configuration is not asserted.
