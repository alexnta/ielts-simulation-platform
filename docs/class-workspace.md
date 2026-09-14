# Class-scoped learning workspace (2026-09-13)

## Approved product outcome
One main learning site. Public practice remains anonymous. Signed-in learners can create
classes and become Owner there, invite Teacher collaborators and Students, and hold different
roles in different classes. Teacher means class-scoped Editor, never global catalogue editor.
Legacy staff account IDs/roles and existing attempts remain compatible; no implicit email-based
account merging or global-role promotion. Production rollout is not part of this change.

## Architecture decision
- Classroom owns typed actor membership (`Candidate` or `Staff` plus UUID), class roles,
  single-use expiring invitation tokens (hash only persisted), assignment and access predicates.
  Existing ownership maps classes.teacher_id to Staff/Owner, never Candidate; new Candidate-owned
  classes leave this legacy column null and use typed membership as the ownership authority. Existing
  class_members map to Candidate/Student. Preserve join codes, archive flags and assignments;
  enforce unique (class_id, actor_kind, actor_id). Only Owner/Admin grants Teacher;
  Teacher can invite Student. Invitation acceptance cannot demote/promote existing members.
  Archived classes cannot issue/accept invites or mutate content/assignments. Current teachers retain
  historical results/marking access through canReview; canTeach/canManage remain active-only.
- Catalog owns exam visibility (`Public` or `Class`), optional owning class UUID and publication
  request state. Existing exams remain Public. New class content is Class by default, scope
  cannot be supplied by the browser. Publication freezes versions; public approval is Admin-only.
  All public lists, version reads, attempt/full-session creation must enforce visibility.
- Typed contracts in buildingblocks/contracts, not cross-module persistence, answer class access
  and catalog access. Actor namespaces prevent a candidate UUID being treated as a staff UUID.
- Public-copy operation is server-side and creates a new identity. Published answer keys are
  never returned by copying: objective keys are cleared in the new draft for the author to fill.
  Existing source-less legacy papers return an actionable unavailable response.
- Class content authoring reuses the established source format/editor. Existing public media
  may be referenced; no new private-media upload promise is made by this pass. Do not widen
  public media upload permissions to all candidates.
- Scoring/Report recognize candidate teachers through Classroom predicates, with no global staff
  authority. Ordinary candidate own-result access stays; legacy Admin/Editor retain existing rights.
- Keep server deadlines, autosave, scoring rules and immutable submitted snapshots unchanged.

## Implementation lanes
1. Classroom module + new access contracts and integration tests: membership, invites, workspace
   list/detail/results/assignments endpoints under /api/workspace/classes.
2. Catalog module + catalog access contract and tests: private authoring, scoped list/details,
   publish/request-public/approve-public/copy and public-read filtering.
3. Leader integrates Attempt guards, Scoring/Report, rate limiting and compatibility fixes.
4. After backend contracts are verified, SPA workspace under /classes with sign-in on the main
   site, invitations, task-first tabs and existing authoring/marking components adapted as needed.
5. Verify module isolation, Maven verify, frontend tests/lint/build, browser smoke/accessibility;
   update memory and record exact evidence. No deployment, secrets or dependencies added.

## Acceptance and adversarial validation
- Candidate can own A, teach B and study C without global privileges.
- Student cannot author, invite teachers, view roster emails/results of others, or grant roles.
- Teacher cannot grant Teacher/Owner, manage another class, or use global admin catalogue APIs.
- Invite preview requires authentication; acceptance explicit, expiration/revocation and duplicate
  acceptance have deterministic behavior; no mutation via GET. Revoked issuers cannot grant access.
- Class/private drafts and published versions absent from public catalogue; guessed IDs cannot
  read content or start standalone/full tests as anonymous, outsiders or removed members.
- Existing public practice, seeded content identity and historical attempts continue to work.
- Scoped authoring cannot overwrite an existing public/other-class exam via source ID/code.
- Published content is immutable, public copy independent, public request not public approval.
- UI hides unauthorized controls, displays role/visibility/status in text, preserves form input
  on errors, disables duplicate submits, supports keyboard/mobile and truthful save status.

## Risk/alternatives
A rename of global Teacher to Editor is rejected: it leaks global content/results and still cannot
represent per-class roles. Merging identity stores is rejected here because credential/hash and
attempt ownership migration would be unnecessarily destructive. Additive typed membership provides
one learner account for new workflows while retaining legacy staff compatibility.
Main failure scenarios: private content leaks through alternate reads (test all entry points),
invites widen roles or race (lock/unique constraints + regression), UI launches unsupported backend
flows (backend first then verified frontend API client). Static public media is not private storage.

## Review resolution
- API/schema changes are explicitly allowed for this feature; DESIGN.md earlier pass-specific
  prohibition is superseded. Actual backend config filename is application.yml, not application.yaml.
- `CatalogAccess.mayStart` accepts candidateId because all existing exam attempts have candidate
  owners (or anonymous), not Staff. Catalog derives owning class from its own immutable scope,
  then constructs Candidate actor and asks ClassroomAccess. A browser-supplied classId is neither
  necessary nor trusted. Any active member can practice class-published content; assignment
  determines teacher report scope. Check full-session advance before opening the next section.
- Existing attempts remain readable by their owner after leaving a class; no new attempts or
  next sections can be opened after losing access. Saved submissions/timers are not rewritten.
- ClassActor kinds are validated at construction against two constants and cannot be arbitrary.
- Public copying is explicitly content-only: strip objective keys and explain that teachers must
  supply their own before publication. This preserves the published-key exposure constraint.

## User-facing workflow
- `/`: public practice library. Account registration/sign-in is optional for public practice.
- `/classes`: signed-in class workspace. Create a class to become Owner there, or join by code
  / invitation. Owner/Teacher/Student labels are local to the opened class.
- Owner invites Teachers or Students. Teacher invites Students. Invitations use an explicit
  preview/accept flow; new membership never changes the account's global role.
- Teachers choose an existing public paper to assign directly, or create a Class-only draft using
  the existing manual/file editor. Content-only public copies omit objective keys and explain why.
- Publish in class before assigning; request public approval separately. Only Admin can approve.
- Co-editing uses a source revision token. Revisions hash canonical JSON, not JSONB whitespace/key order. A stale save must return a conflict, preserve the editor
  input and ask the user to reload/reconcile rather than overwrite another teacher's work.
- Existing staff may use a clearly identified staff session; do not silently merge it with a
  learner account in the same browser. Legacy `/admin` functions remain compatible.

## Local verification environment
API entry point is `backend/api/src/main/java/com/ielts/api/IeltsApiApplication.java`, built with
`backend/pom.xml` / `backend/mvnw`. Configuration `backend/api/src/main/resources/application.yml`
uses `IELTS_PORT` (default 5081), PostgreSQL and Redis; module Flyway scripts run at startup.
Frontend `frontend/ielts-web/src/main.tsx` mounts the SPA. Vite's proxy defaults to 5080 for the
existing compose workflow; use `VITE_API_PROXY_TARGET=http://localhost:5081` for a direct API host.
No Directory.Build.props/appsettings/launchSettings or ASP.NET host remains authoritative.
Use isolated Testcontainers PostgreSQL for integration tests, never the running production DB.

## Delivered routes and scope
| Surface | Purpose |
| --- | --- |
| `/classes` | Create/join/list classes with explicit class role |
| `/classes/:classId` | Assignments, Papers, Members, Results according to role |
| `/classes/invite#token=...` | Authenticated POST preview and explicit invite acceptance |
| `/classes/:classId/papers/new` and draft edit route | Existing manual/file authoring with scoped Save |
| `/classes/:classId/marking` | Class-assigned Writing queue and annotation tools |
| `/admin/publication-requests` | Admin-only read-only content review, approve/reject |
| `/api/workspace/classes/**` | Typed membership/invitations, assignments/results, class papers |
| `/api/workspace/marking/writing/**` | Existing marking engine with live class predicates |
| `/api/admin/catalog/publication-requests/**` | Public moderation, serialized per exam |

`V103__class_scoped_catalog.sql` defaults existing exams to Public/Approved and adds class
provenance. `V702__typed_class_workspace.sql` converts existing candidate members to Student,
backfills Staff/Owner rows, makes the legacy teacher column optional for new candidate owners,
and adds hashed single-use invites. No stored role IDs or published content hashes change.
The .NET content-hash fixture adds scope columns only; its copied content/hashes remain intact.
Answer-key updates validate the whole batch before mutating managed entities.

### Deliberate limits
- No production deployment, account-store merge, new package, private-media upload, live
  simultaneous cursor editing, or private answer-key copying.
- Authoring has explicit Save with revision conflict protection, not background autosave.
  Exam-answer autosave remains the existing durable batched flow.
- Legacy staff/global Editor capabilities stay compatible; class Teacher does not grant them.
  The staff-session toggle is explicit; staff cannot silently start a candidate-owned sitting.
- Browser checks use mocked API contracts on local Vite preview; PostgreSQL integration tests separately
  exercise actual REST/auth/migrations. These are not production end-to-end claims.

## Verification evidence (2026-09-13)
- Backend full reactor: `cd backend && ./mvnw verify` exercised all suites. Initial failures were
  diagnosed and repaired: legacy .NET fixture lacked additive scope columns; a 422 assertion used
  a deprecated enum alias; two new public test fixtures reused globally derived part IDs.
  Stored content/hashes and production data were not edited. After fixture isolation, reran
  `./mvnw -pl api -am -Dtest=WorkspaceCatalogPostgreSqlIntegrationTests,WorkspaceClassroomMigrationTests -Dsurefire.failIfNoSpecifiedTests=false test`:
  **6 passed, BUILD SUCCESS**. This also verifies actual V701-to-V702 migration with a Candidate
  and Staff sharing the same UUID, preserving join code, archive state and assignments.
- Final fresh Surefire reports across reactor suites + reruns: **243 tests, 0 failures, 0 errors,
  0 skipped**. Stale pre-session reports were explicitly excluded. The full verify command was
  not rerun after the final test-only fixture repair; packaging was separately verified with
  `cd backend && ./mvnw -DskipTests package`: **BUILD SUCCESS**.
- `cd frontend/ielts-web && npm test -- --maxWorkers=1`: **204 tests passed**.
- `cd frontend/ielts-web && npm run lint && npm run build`: passed; lazy workspace/admin chunks
  produced, no added packages, no lint suppression.
- `cd tests/e2e && npm run typecheck`: passed.
- Local built-asset server: `cd frontend/ielts-web && npm run preview -- --host 127.0.0.1 --port 4176`.
- `cd tests/e2e && E2E_BASE_URL=http://127.0.0.1:4176 npx playwright test specs/class-workspace.spec.ts specs/entry-polish.spec.ts --reporter=list`:
  **5 passed**, including role visibility, explicit authenticated invite acceptance, keyboard focus,
  desktop/mobile overflow and axe checks. Screenshots are under ignored `tests/e2e/test-results/`.
  An earlier dev-server axe timeout under low-memory concurrent test load passed on the final
  preview run; it was not bypassed by disabling rules.
- `git diff --check`: passed. Backend fix review: accepted, no remaining blocker in reviewed slice.
- No deployment, production migration, commit, push, credential change or unrelated screenshot edit.
